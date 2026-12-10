package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsPlan;
import com.company.pm.inspection.entity.InsTask;
import com.company.pm.inspection.entity.InsTaskLog;
import com.company.pm.inspection.mapper.InsTaskLogMapper;
import com.company.pm.inspection.mapper.InsTaskMapper;
import com.company.pm.inspection.support.InsCycleCalculator;
import com.company.pm.inspection.support.InsTaskNoGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 点检任务生成。核心要求只有一条：<b>重复跑不重复建</b>。
 *
 * <p>幂等靠 {@code uk_ins_task_slot(plan_id, biz_date, slot, target_id)} + 先查后写：
 * 存在且 {@code PENDING} 才刷新窗口与执行人，{@code IN_PROGRESS} / {@code DONE} / {@code TIMEOUT} / {@code VOID}
 * 一律不动。跑 3 次与跑 1 次的结果必须完全一样，这是 S3 的验收线（断言 5）。
 *
 * <p>本方法**故意不套一个大事务**：一天几百条任务的事务会长时间持锁，
 * 中途失败也已经插进去的会留着，下次跑补上即可 —— 幂等本来就允许这种重入。
 */
@Slf4j
@Service
public class InsTaskGenService {

    private final InsPlanService planService;
    private final InsTplService tplService;
    private final InsTaskMapper taskMapper;
    private final InsTaskLogMapper taskLogMapper;
    private final InsCycleCalculator calculator;
    private final InsTaskNoGenerator taskNoGenerator;
    private final JdbcTemplate jdbcTemplate;

    public InsTaskGenService(InsPlanService planService,
                             InsTplService tplService,
                             InsTaskMapper taskMapper,
                             InsTaskLogMapper taskLogMapper,
                             InsCycleCalculator calculator,
                             InsTaskNoGenerator taskNoGenerator,
                             JdbcTemplate jdbcTemplate) {
        this.planService = planService;
        this.tplService = tplService;
        this.taskMapper = taskMapper;
        this.taskLogMapper = taskLogMapper;
        this.calculator = calculator;
        this.taskNoGenerator = taskNoGenerator;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 一次生成的统计，日志与回归脚本都看它。
     * {@code existing} 是该业务日跑完之后库里的任务总数（含手工任务）——
     * 断言 5「连跑 3 次任务数不变」直接比它，比数 created 更硬。
     */
    public record GenStat(LocalDate date, int plans, int created, int refreshed, int skipped,
                          long existing) {
        public int touched() {
            return created + refreshed;
        }
    }

    /**
     * 生成某一天的任务。
     *
     * @param d 业务日（跨天班也是这一天，窗口结束可以落在次日）
     */
    public GenStat generateFor(LocalDate d) {
        int created = 0;
        int refreshed = 0;
        int skipped = 0;
        List<InsPlan> plans = planService.activePlans();

        // 一次生成内复用，否则分类计划每台设备都要查一遍人名/组名
        Map<Long, String> userNames = new HashMap<>();
        Map<Long, String> groupNames = new HashMap<>();

        for (InsPlan p : plans) {
            if (!inEffectiveRange(p, d)) {
                continue;
            }
            if (p.getSkipWeekend() != null && p.getSkipWeekend() == 1 && calculator.isWeekend(d)) {
                continue;
            }
            if (!calculator.due(p, d)) {
                continue;
            }
            // 取「这一天的窗口开始时刻」的已发布版本 —— 提前发布次日生效的新版不会被今天用到
            Long verId = tplService.publishedVersionAt(p.getTplId(), calculator.windowStart(p, d));
            if (verId == null) {
                log.warn("点检计划 {} 在 {} 没有生效的已发布模板版本，本日跳过", p.getId(), d);
                skipped++;
                continue;
            }
            List<Target> targets = resolveTargets(p);
            if (targets.isEmpty()) {
                // 设备全部停用/报废/不在用：不是错误，计划留着等设备恢复
                log.debug("点检计划 {} 在 {} 没有可用目标设备", p.getId(), d);
                skipped++;
                continue;
            }
            int slotCount = calculator.runTimes(p).size();
            for (Target t : targets) {
                for (int slot = 0; slot < slotCount; slot++) {
                    switch (upsertTask(p, t, verId, d, slot, userNames, groupNames)) {
                        case CREATED -> created++;
                        case REFRESHED -> refreshed++;
                        default -> skipped++;
                    }
                }
            }
        }
        Long existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ins_task WHERE deleted = 0 AND biz_date = ?", Long.class, d);
        GenStat stat = new GenStat(d, plans.size(), created, refreshed, skipped,
                existing == null ? 0 : existing);
        log.info("点检任务生成 {}：计划 {} 条，新建 {}，刷新 {}，跳过 {}，当日库内共 {} 条",
                d, stat.plans(), created, refreshed, skipped, stat.existing());
        return stat;
    }

    /** 所有启用计划里最大的提前天数（0-30），给定时任务决定往后生成几天 */
    public int maxAdvanceDays() {
        Integer max = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(advance_days), 0) FROM ins_plan WHERE deleted = 0 AND active = 1",
                Integer.class);
        return Math.max(0, Math.min(max == null ? 0 : max, 30));
    }

    // ---------------------------------------------------------------- 目标展开

    /** 任务目标快照：id + 名称 + 责任人（责任人来自设备台账，KEEPER 模式用） */
    private record Target(Long id, String name, Long keeperId, String keeperName) {
    }

    /**
     * 展开计划目标。
     * <ul>
     *   <li>{@code ASSET}：就是这一台，且必须 {@code active=1 && status=IN_USE}</li>
     *   <li>{@code CATEGORY}：含全部子孙分类；同样只取在用设备</li>
     * </ul>
     * 只取在用的口径是硬要求 —— 停用/报废设备生成了任务，现场扫码扫不出东西，只会白跑。
     */
    private List<Target> resolveTargets(InsPlan p) {
        if (InsConstants.TARGET_ASSET.equals(p.getTargetType())) {
            return queryTargets("AND a.id = ?", p.getTargetId());
        }
        Set<Long> categoryIds = expandCategories(p.getTargetId());
        if (categoryIds.isEmpty()) {
            return List.of();
        }
        String in = categoryIds.stream().map(x -> "?").collect(Collectors.joining(","));
        return queryTargets("AND a.category_id IN (" + in + ")", categoryIds.toArray());
    }

    private List<Target> queryTargets(String extraCondition, Object... args) {
        // LEFT JOIN 里带 status=1：责任人账号停用/删除就当作「没有责任人」，走兜底分组
        String sql = "SELECT a.id, a.name, a.keeper_id, u.real_name AS keeper_name"
                + " FROM eqp_asset a"
                + " LEFT JOIN sys_user u ON u.id = a.keeper_id AND u.deleted = 0 AND u.status = 1"
                + " WHERE a.deleted = 0 AND a.active = 1 AND a.status = 'IN_USE' "
                + extraCondition
                + " ORDER BY a.id";
        List<Target> out = new ArrayList<>();
        for (Map<String, Object> r : jdbcTemplate.queryForList(sql, args)) {
            Object kid = r.get("keeper_id");
            Object kname = r.get("keeper_name");
            out.add(new Target(
                    ((Number) r.get("id")).longValue(),
                    (String) r.get("name"),
                    kid == null ? null : ((Number) kid).longValue(),
                    kname == null ? null : (String) kname));
        }
        return out;
    }

    /**
     * 分类树一次加载到内存里 BFS 展开（{@code eqp_category} 没有 path 字段）。
     * 分类总数几百条，全表加载比递归查询快得多；BFS + visited 集合天然防环。
     */
    private Set<Long> expandCategories(Long rootId) {
        Set<Long> out = new LinkedHashSet<>();
        if (rootId == null) {
            return out;
        }
        List<Map<String, Object>> all = jdbcTemplate.queryForList(
                "SELECT id, parent_id FROM eqp_category WHERE deleted = 0");
        Map<Long, List<Long>> children = new HashMap<>();
        for (Map<String, Object> r : all) {
            Object pid = r.get("parent_id");
            long parent = pid == null ? 0L : ((Number) pid).longValue();
            children.computeIfAbsent(parent, k -> new ArrayList<>())
                    .add(((Number) r.get("id")).longValue());
        }
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            Long cur = queue.poll();
            if (!out.add(cur)) {
                continue;
            }
            for (Long child : children.getOrDefault(cur, List.of())) {
                queue.add(child);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- 任务写入

    private enum Upsert {
        CREATED, REFRESHED, SKIPPED
    }

    private Upsert upsertTask(InsPlan p, Target t, Long verId, LocalDate d, int slot,
                              Map<Long, String> userNames, Map<Long, String> groupNames) {
        InsTask exist = taskMapper.selectOne(new LambdaQueryWrapper<InsTask>()
                .eq(InsTask::getPlanId, p.getId())
                .eq(InsTask::getBizDate, d)
                .eq(InsTask::getSlot, slot)
                .eq(InsTask::getTargetId, t.id()));

        LocalDateTime ws = calculator.windowStart(p, d);
        LocalDateTime we = calculator.windowEnd(p, d);
        Assignee a = resolveAssignee(p, t, userNames, groupNames);

        if (exist == null) {
            InsTask task = new InsTask();
            task.setTaskNo(taskNoGenerator.next(d));
            task.setPlanId(p.getId());
            task.setBizDate(d);
            task.setSlot(slot);
            // 任务一律记具体设备，分类只存在于计划上；执行页/扫码都按设备走
            task.setTargetType(InsConstants.TARGET_ASSET);
            task.setTargetId(t.id());
            task.setTargetName(t.name());
            task.setTplVerId(verId);
            task.setWindowStartAt(ws);
            task.setWindowEndAt(we);
            task.setAssigneeType(a.type());
            task.setAssigneeId(a.userId());
            task.setAssigneeGroupId(a.groupId());
            task.setAssigneeName(a.name());
            task.setStatus(InsConstants.TASK_PENDING);
            task.setSource(InsConstants.SOURCE_AUTO);
            task.setLateFlag(0);
            taskMapper.insert(task);
            writeLog(task.getId(), InsConstants.ACT_CREATE, null, InsConstants.TASK_PENDING,
                    a.isPending() ? "计划自动生成；责任人缺失且无兜底分组，待认领" : "计划自动生成");
            return Upsert.CREATED;
        }

        // 人已经在做了，或者已经结束：窗口与执行人都不许再改
        if (!InsConstants.TASK_PENDING.equals(exist.getStatus())) {
            return Upsert.SKIPPED;
        }
        exist.setWindowStartAt(ws);
        exist.setWindowEndAt(we);
        exist.setAssigneeType(a.type());
        exist.setAssigneeId(a.userId());
        exist.setAssigneeGroupId(a.groupId());
        exist.setAssigneeName(a.name());
        taskMapper.updateById(exist);
        return Upsert.REFRESHED;
    }

    /** 派单结果：三者都空表示「待认领」 */
    private record Assignee(String type, Long userId, Long groupId, String name) {
        static Assignee pending() {
            return new Assignee(null, null, null, null);
        }

        static Assignee user(Long id, String name) {
            return new Assignee(InsConstants.ASSIGN_USER, id, null, name);
        }

        static Assignee group(Long id, String name) {
            return new Assignee(InsConstants.ASSIGN_GROUP, null, id, name);
        }

        boolean isPending() {
            return type == null;
        }
    }

    /**
     * 执行人解析，三档兜底：
     * <ol>
     *   <li>{@code KEEPER}：设备 {@code keeper_id} → 账号停用/为空则落 {@code fallback_group_id}</li>
     *   <li>{@code USER} / {@code GROUP}：计划上直取；账号停用则同样落兜底组</li>
     *   <li>都解析不出 → 待认领（{@code assignee_*} 全空），日志里留一条</li>
     * </ol>
     */
    private Assignee resolveAssignee(InsPlan p, Target t,
                                     Map<Long, String> userNames, Map<Long, String> groupNames) {
        String type = p.getAssigneeType();
        if (InsConstants.ASSIGN_USER.equals(type)) {
            String name = userName(p.getAssigneeId(), userNames);
            return name == null ? fallback(p, groupNames) : Assignee.user(p.getAssigneeId(), name);
        }
        if (InsConstants.ASSIGN_GROUP.equals(type)) {
            String name = groupName(p.getAssigneeId(), groupNames);
            return name == null ? Assignee.pending() : Assignee.group(p.getAssigneeId(), name);
        }
        // KEEPER
        if (t.keeperId() != null && t.keeperName() != null) {
            return Assignee.user(t.keeperId(), t.keeperName());
        }
        return fallback(p, groupNames);
    }

    private Assignee fallback(InsPlan p, Map<Long, String> groupNames) {
        if (p.getFallbackGroupId() == null) {
            return Assignee.pending();
        }
        String name = groupName(p.getFallbackGroupId(), groupNames);
        return name == null ? Assignee.pending() : Assignee.group(p.getFallbackGroupId(), name);
    }

    private String userName(Long userId, Map<Long, String> cache) {
        if (userId == null) {
            return null;
        }
        return cache.computeIfAbsent(userId, id -> {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT real_name FROM sys_user WHERE deleted = 0 AND status = 1 AND id = ?", id);
            return rows.isEmpty() ? null : (String) rows.get(0).get("real_name");
        });
    }

    private String groupName(Long groupId, Map<Long, String> cache) {
        if (groupId == null) {
            return null;
        }
        return cache.computeIfAbsent(groupId, id -> {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT name FROM ins_group WHERE deleted = 0 AND active = 1 AND id = ?", id);
            return rows.isEmpty() ? null : (String) rows.get(0).get("name");
        });
    }

    private void writeLog(Long taskId, String action, String from, String to, String note) {
        InsTaskLog l = new InsTaskLog();
        l.setTaskId(taskId);
        l.setAction(action);
        l.setFromStatus(from);
        l.setToStatus(to);
        l.setNote(note);
        l.setOperatorName("系统");
        l.setCreatedAt(LocalDateTime.now());
        taskLogMapper.insert(l);
    }

    private static boolean inEffectiveRange(InsPlan p, LocalDate d) {
        if (p.getEffectiveFrom() == null || d.isBefore(p.getEffectiveFrom())) {
            return false;
        }
        return p.getEffectiveTo() == null || !d.isAfter(p.getEffectiveTo());
    }
}

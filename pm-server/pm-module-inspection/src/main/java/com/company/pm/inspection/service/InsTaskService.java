package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsTaskQuery;
import com.company.pm.inspection.dto.request.InsManualTaskRequest;
import com.company.pm.inspection.dto.vo.InsTaskLogVo;
import com.company.pm.inspection.dto.vo.InsTaskVo;
import com.company.pm.inspection.entity.InsTask;
import com.company.pm.inspection.mapper.InsTaskMapper;
import com.company.pm.inspection.support.InsAssetGuard;
import com.company.pm.inspection.support.InsCycleCalculator;
import com.company.pm.inspection.support.InsTaskNoGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 点检任务：查询 + 现场操作（认领 / 转派 / 开始 / 作废 / 释放）+ 手工任务。
 *
 * <p>状态推进只认 {@link InsConstants} 里的集合，不散落硬编码：
 * <ul>
 *   <li>{@code TASK_ASSIGNABLE}（只有 PENDING）→ 认领、转派</li>
 *   <li>{@code TASK_CLOSABLE}（PENDING / IN_PROGRESS）→ 作废</li>
 *   <li>开始执行：PENDING → IN_PROGRESS（重复调用幂等返回）</li>
 * </ul>
 *
 * <p><b>已结束（DONE / TIMEOUT / VOID）的任务一律不许改执行人</b> —— 改了就说不清
 * 「谁做的这一单」，报表及时率也跟着失真。违反时统一 {@code 13005}（断言 14 的口径）。
 *
 * <p>每个动作都写 {@code ins_task_log}（断言 8）；操作人取登录态，定时任务那条走
 * {@link InsTaskLogService} 的「系统」分支。
 */
@Service
public class InsTaskService {

    private final InsTaskMapper taskMapper;
    private final JdbcTemplate jdbcTemplate;
    private final InsTaskLogService logService;
    private final InsTaskNoGenerator taskNoGenerator;
    private final InsTplService tplService;
    private final InsAssetGuard assetGuard;

    public InsTaskService(InsTaskMapper taskMapper,
                          JdbcTemplate jdbcTemplate,
                          InsTaskLogService logService,
                          InsTaskNoGenerator taskNoGenerator,
                          InsTplService tplService,
                          InsAssetGuard assetGuard) {
        this.taskMapper = taskMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.logService = logService;
        this.taskNoGenerator = taskNoGenerator;
        this.tplService = tplService;
        this.assetGuard = assetGuard;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<InsTaskVo> page(InsTaskQuery q) {
        LambdaQueryWrapper<InsTask> w = new LambdaQueryWrapper<>();
        w.eq(q.getBizDate() != null, InsTask::getBizDate, q.getBizDate());
        w.ge(q.getDateFrom() != null, InsTask::getBizDate, q.getDateFrom());
        w.le(q.getDateTo() != null, InsTask::getBizDate, q.getDateTo());
        w.eq(q.getPlanId() != null, InsTask::getPlanId, q.getPlanId());
        w.eq(StringUtils.hasText(q.getStatus()), InsTask::getStatus, q.getStatus());
        w.eq(StringUtils.hasText(q.getSource()), InsTask::getSource, q.getSource());
        w.eq(StringUtils.hasText(q.getTargetType()), InsTask::getTargetType, q.getTargetType());
        w.eq(q.getTargetId() != null, InsTask::getTargetId, q.getTargetId());
        w.eq(q.getAssigneeId() != null, InsTask::getAssigneeId, q.getAssigneeId());
        w.eq(q.getAssigneeGroupId() != null, InsTask::getAssigneeGroupId, q.getAssigneeGroupId());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsTask::getTaskNo, kw).or().like(InsTask::getTargetName, kw));
        }
        w.orderByAsc(InsTask::getBizDate).orderByAsc(InsTask::getWindowStartAt)
                .orderByAsc(InsTask::getSlot).orderByAsc(InsTask::getId);

        Page<InsTask> p = taskMapper.selectPage(q.toPage(), w);
        List<InsTaskVo> vos = p.getRecords().stream().map(InsTaskVo::of).collect(Collectors.toList());
        fillPlanNames(p.getRecords(), vos);
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 详情带操作轨迹 */
    public InsTaskVo detail(Long id) {
        InsTask t = requireTask(id);
        InsTaskVo v = InsTaskVo.of(t);
        fillPlanNames(List.of(t), List.of(v));
        v.setLogs(logService.listOf(id).stream().map(InsTaskLogVo::of).collect(Collectors.toList()));
        return v;
    }

    // ---------------------------------------------------------------- 移动端

    /**
     * 移动端「我的任务」：一次往返给出三个桶（待办 / 已完成 / 超时）。
     *
     * <p>为什么要单开一个接口：现场手机弱网，任务列表是打开 App 的第一屏，
     * 三 Tab 各查一次就是三个往返、三次转圈；这里一次查询按状态分桶返回。
     *
     * <p>归属口径（与 {@code ins_group_user} 对齐）——满足任一即算「我的」：
     * <ul>
     *   <li>指派给我（{@code assignee_id = 我}）</li>
     *   <li>指派到我所在的点检分组（{@code assignee_group_id ∈ 我的分组}）</li>
     *   <li><b>还没人认领的待执行任务</b>：现场谁碰到谁认领，不给入口就没人做得到</li>
     * </ul>
     * 分组与未认领只放进「待办」桶，已完成/超时不掺别人的单。
     *
     * @param dateFrom 业务日起（含），默认最近 7 天
     * @param limit    每个桶最多返回多少条，默认 50
     */
    public Map<String, Object> myTasks(LoginUser me, LocalDate dateFrom, int limit) {
        LocalDate from = dateFrom == null ? LocalDate.now().minusDays(6) : dateFrom;
        int cap = limit <= 0 ? 50 : Math.min(limit, 200);
        List<Long> groups = myGroupIds(me.getId());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("todo", bucket(me.getId(), groups, from,
                List.of(InsConstants.TASK_PENDING, InsConstants.TASK_DOING), cap, true));
        out.put("done", bucket(me.getId(), groups, from, List.of(InsConstants.TASK_DONE), cap, false));
        out.put("timeout", bucket(me.getId(), groups, from, List.of(InsConstants.TASK_TIMEOUT), cap, false));
        out.put("dateFrom", from);
        return out;
    }

    /** 我在哪些点检分组里（组长与成员都算） */
    private List<Long> myGroupIds(Long userId) {
        if (userId == null) {
            return List.of();
        }
        return jdbcTemplate.queryForList(
                "SELECT group_id FROM ins_group_user WHERE user_id = ?", Long.class, userId);
    }

    private List<InsTaskVo> bucket(Long userId, List<Long> groups, LocalDate from,
                                   List<String> statuses, int limit, boolean withClaimable) {
        LambdaQueryWrapper<InsTask> w = new LambdaQueryWrapper<>();
        w.ge(InsTask::getBizDate, from);
        w.in(InsTask::getStatus, statuses);
        w.and(x -> {
            x.eq(userId != null, InsTask::getAssigneeId, userId);
            if (!groups.isEmpty()) {
                x.or(y -> y.in(InsTask::getAssigneeGroupId, groups));
            }
            if (withClaimable) {
                x.or(y -> y.isNull(InsTask::getAssigneeId).eq(InsTask::getStatus, InsConstants.TASK_PENDING));
            }
        });
        if (withClaimable) {
            // 待办按时间窗正序：快到点的排前面，现场从最紧的开始做
            w.orderByAsc(InsTask::getWindowStartAt).orderByDesc(InsTask::getId);
        } else {
            w.orderByDesc(InsTask::getFinishedAt).orderByDesc(InsTask::getId);
        }

        List<InsTask> rows = taskMapper.selectPage(new Page<>(1, limit), w).getRecords();
        List<InsTaskVo> vos = rows.stream().map(InsTaskVo::of).collect(Collectors.toList());
        fillPlanNames(rows, vos);
        return vos;
    }

    /** 某业务日按计划 + 设备分组的任务数（回归脚本核对目标展开用） */
    public List<Map<String, Object>> countByPlan(LocalDate bizDate) {
        return jdbcTemplate.queryForList(
                "SELECT plan_id, target_id, COUNT(*) AS c FROM ins_task"
                        + " WHERE deleted = 0 AND biz_date = ? GROUP BY plan_id, target_id"
                        + " ORDER BY plan_id, target_id",
                bizDate);
    }

    // ---------------------------------------------------------------- 现场操作

    /** 认领：待执行、且尚未被别人认领 */
    @Transactional
    public void claim(Long id) {
        InsTask t = requireTask(id);
        LoginUser me = UserContext.require();
        if (!InsConstants.TASK_PENDING.equals(t.getStatus())) {
            throw taken("任务当前状态：" + InsConstants.taskStatusLabel(t.getStatus()) + "，不能认领");
        }
        if (t.getAssigneeId() != null && !t.getAssigneeId().equals(me.getId())) {
            throw taken("该任务已被 " + (t.getAssigneeName() == null ? "他人" : t.getAssigneeName()) + " 认领");
        }
        String fromName = t.getAssigneeName();
        assignTo(t, me.getId(), me.getRealName());
        taskMapper.updateById(t);
        logService.write(t.getId(), InsConstants.ACT_CLAIM, InsConstants.TASK_PENDING,
                InsConstants.TASK_PENDING,
                fromName == null ? "认领待认领任务" : "从 " + fromName + " 接手");
    }

    /**
     * 转派：只允许 {@code PENDING} —— 已开始执行、已完成、已超时、已作废都不能换人。
     * 断言 14 就是这条（{@code DONE} 任务转派返回 {@code 13005}）。
     */
    @Transactional
    public void transfer(Long id, Long toUserId, String note) {
        InsTask t = requireTask(id);
        if (!InsConstants.TASK_ASSIGNABLE.contains(t.getStatus())) {
            throw taken("任务当前状态：" + InsConstants.taskStatusLabel(t.getStatus()) + "，不能再转派");
        }
        if (toUserId == null) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "请选择转派给谁");
        }
        Map<String, Object> user = activeUser(toUserId);
        if (user == null) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "目标人员不存在或已停用");
        }
        String toName = (String) user.get("real_name");
        String fromName = t.getAssigneeName();
        assignTo(t, toUserId, toName);
        taskMapper.updateById(t);
        logService.write(t.getId(), InsConstants.ACT_TRANSFER, InsConstants.TASK_PENDING,
                InsConstants.TASK_PENDING,
                (fromName == null ? "待认领" : fromName) + " → " + toName
                        + (StringUtils.hasText(note) ? "：" + note.trim() : ""));
    }

    /**
     * 开始执行：{@code PENDING → IN_PROGRESS}。
     * 重复调用直接返回（现场网络抖动重试很常见，不该报错）；
     * 无主任务顺手认领给当前用户，避免「人人可做、人人不做」。
     */
    @Transactional
    public void start(Long id) {
        InsTask t = requireTask(id);
        if (InsConstants.TASK_DOING.equals(t.getStatus())) {
            return;
        }
        if (!InsConstants.TASK_PENDING.equals(t.getStatus())) {
            throw taken("任务当前状态：" + InsConstants.taskStatusLabel(t.getStatus()) + "，不能开始执行");
        }
        // 二次校验设备状态：报废/停用/维修中不许开工（每日 00:20 才巡检，中间这段不能放过）
        if (InsConstants.TARGET_ASSET.equals(t.getTargetType())) {
            assetGuard.requireUsable(t.getTargetId(), "开始执行");
        }
        LoginUser me = UserContext.require();
        StringBuilder note = new StringBuilder("开始执行");
        if (t.getAssigneeId() == null) {
            assignTo(t, me.getId(), me.getRealName());
            note.append("；原为待认领，自动认领给当前用户");
        }
        t.setStatus(InsConstants.TASK_DOING);
        t.setStartedAt(LocalDateTime.now());
        taskMapper.updateById(t);
        logService.write(t.getId(), InsConstants.ACT_START, InsConstants.TASK_PENDING,
                InsConstants.TASK_DOING, note.toString());
    }

    /**
     * 作废（需管理态，见 Controller 的 {@code @RequireManagePassword}）。
     * 已完成 / 已超时 / 已作废不许作废 —— 那等于把已经发生的事抹掉。
     */
    @Transactional
    public void voidTask(Long id, String reason) {
        InsTask t = requireTask(id);
        if (!InsConstants.TASK_CLOSABLE.contains(t.getStatus())) {
            throw taken("任务当前状态：" + InsConstants.taskStatusLabel(t.getStatus()) + "，不能作废");
        }
        if (!StringUtils.hasText(reason)) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "请填写作废原因");
        }
        String from = t.getStatus();
        t.setStatus(InsConstants.TASK_VOID);
        t.setVoidReason(InsConstants.VOID_MANUAL);
        t.setVoidBy(UserContext.userId());
        t.setVoidAt(LocalDateTime.now());
        taskMapper.updateById(t);
        logService.write(t.getId(), InsConstants.ACT_VOID, from, InsConstants.TASK_VOID, reason.trim());
    }

    /**
     * 强制释放回待认领（需管理态）。只允许 {@code PENDING}：
     * 执行中的任务释放掉，已经填了一半的记录就找不到主了。
     */
    @Transactional
    public void release(Long id, String note) {
        InsTask t = requireTask(id);
        if (!InsConstants.TASK_PENDING.equals(t.getStatus())) {
            throw taken("任务当前状态：" + InsConstants.taskStatusLabel(t.getStatus()) + "，不能释放");
        }
        String fromName = t.getAssigneeName();
        t.setAssigneeType(null);
        t.setAssigneeId(null);
        t.setAssigneeGroupId(null);
        t.setAssigneeName(null);
        taskMapper.updateById(t);
        logService.write(t.getId(), InsConstants.ACT_RELEASE, InsConstants.TASK_PENDING,
                InsConstants.TASK_PENDING,
                (fromName == null ? "本已待认领" : "从 " + fromName + " 释放回待认领")
                        + (StringUtils.hasText(note) ? "：" + note.trim() : ""));
    }

    // ---------------------------------------------------------------- 手工任务

    /**
     * 现场手工发起一条任务：{@code plan_id} 为空、{@code source = MANUAL}。
     * 没有计划就没有 {@code uk_ins_task_slot} 约束，同一天可对同一设备发多条。
     */
    @Transactional
    public Long createManual(InsManualTaskRequest req) {
        Map<String, Object> asset = usableAsset(req.getTargetId());
        if (asset == null) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE, "设备不存在、已停用或已报废");
        }
        LocalDate bizDate = req.getBizDate() == null ? LocalDate.now() : req.getBizDate();
        Long verId = tplService.publishedVersionAt(req.getTplId(), bizDate.atStartOfDay());
        if (verId == null) {
            throw new BizException(InsConstants.ERR_TPL_NO_RELEASE,
                    "该模板在 " + bizDate + " 还没有生效的已发布版本");
        }
        LocalTime start = StringUtils.hasText(req.getWindowStart())
                ? parseTime(req.getWindowStart(), "窗口开始时间") : LocalTime.of(8, 0);
        LocalTime end = StringUtils.hasText(req.getWindowEnd())
                ? parseTime(req.getWindowEnd(), "窗口结束时间") : LocalTime.of(10, 0);
        LocalDateTime startAt = bizDate.atTime(start);
        LocalDateTime endAt = bizDate.atTime(end);
        if (!endAt.isAfter(startAt)) {
            endAt = endAt.plusDays(1);
        }

        Long assigneeId = req.getAssigneeId() != null ? req.getAssigneeId() : UserContext.require().getId();
        String assigneeName = nameOf(assigneeId);
        if (assigneeName == null) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "指定执行人不存在或已停用");
        }

        InsTask t = new InsTask();
        t.setTaskNo(taskNoGenerator.next(bizDate));
        t.setPlanId(null);
        t.setBizDate(bizDate);
        t.setSlot(0);
        t.setTargetType(InsConstants.TARGET_ASSET);
        t.setTargetId(req.getTargetId());
        t.setTargetName((String) asset.get("name"));
        t.setTplVerId(verId);
        t.setWindowStartAt(startAt);
        t.setWindowEndAt(endAt);
        assignTo(t, assigneeId, assigneeName);
        t.setStatus(InsConstants.TASK_PENDING);
        t.setSource(InsConstants.SOURCE_MANUAL);
        t.setLateFlag(0);
        taskMapper.insert(t);
        logService.write(t.getId(), InsConstants.ACT_CREATE, null, InsConstants.TASK_PENDING,
                "现场手工发起" + (StringUtils.hasText(req.getNote()) ? "：" + req.getNote().trim() : ""));
        return t.getId();
    }

    // ---------------------------------------------------------------- 内部

    private InsTask requireTask(Long id) {
        InsTask t = taskMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("点检任务不存在：" + id);
        }
        return t;
    }

    /** 13005：任务已被他人完成 / 当前状态不允许该动作 */
    private static BizException taken(String msg) {
        return new BizException(InsConstants.ERR_TASK_TAKEN, msg);
    }

    private void assignTo(InsTask t, Long userId, String userName) {
        t.setAssigneeType(InsConstants.ASSIGN_USER);
        t.setAssigneeId(userId);
        t.setAssigneeGroupId(null);
        t.setAssigneeName(userName);
    }

    private Map<String, Object> activeUser(Long userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, real_name FROM sys_user WHERE deleted = 0 AND status = 1 AND id = ?", userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String nameOf(Long userId) {
        Map<String, Object> u = activeUser(userId);
        return u == null ? null : (String) u.get("real_name");
    }

    /** 可用的目标设备：active=1 且状态在用 */
    private Map<String, Object> usableAsset(Long assetId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name FROM eqp_asset"
                        + " WHERE deleted = 0 AND active = 1 AND status = 'IN_USE' AND id = ?", assetId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static LocalTime parseTime(String v, String field) {
        LocalTime t = InsCycleCalculator.tryParseTime(v);
        if (t == null) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, field + "格式应为 HH:mm：" + v);
        }
        return t;
    }

    private void fillPlanNames(List<InsTask> rows, List<InsTaskVo> vos) {
        List<Long> planIds = rows.stream().map(InsTask::getPlanId)
                .filter(Objects::nonNull).distinct().toList();
        if (planIds.isEmpty()) {
            return;
        }
        Map<Long, String> names = new HashMap<>();
        for (Map<String, Object> r : jdbcTemplate.queryForList(
                "SELECT id, name FROM ins_plan WHERE deleted = 0 AND id IN ("
                        + planIds.stream().map(x -> "?").collect(Collectors.joining(",")) + ")",
                planIds.toArray())) {
            names.put(((Number) r.get("id")).longValue(), (String) r.get("name"));
        }
        for (int i = 0; i < rows.size(); i++) {
            vos.get(i).setPlanName(names.get(rows.get(i).getPlanId()));
        }
    }
}

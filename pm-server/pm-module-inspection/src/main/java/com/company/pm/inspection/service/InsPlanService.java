package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsPlanQuery;
import com.company.pm.inspection.dto.request.InsPlanSaveRequest;
import com.company.pm.inspection.dto.vo.InsPlanVo;
import com.company.pm.inspection.entity.InsPlan;
import com.company.pm.inspection.mapper.InsPlanMapper;
import com.company.pm.inspection.support.InsCycleCalculator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 点检计划。一条计划 = 一个目标 × 一个模板 × 一套周期 × 一组班次。
 *
 * <p>保存时的校验分两层：注解只挡「必填 / 超长」，业务口径全在这里，因为要带业务码
 * （{@code 13012} 重复、{@code 13002} 模板无已发布版本、{@code 13003} 目标不可用）。
 *
 * <p><b>重复判定的口径是「同目标 + 同模板 + 同周期 + 同周期值 + 同班次 + 同时间窗」</b>
 * （{@code 13012}）。只比到「周期类型」不够 —— 「每月 15 号」和「每月 20 号」是两条正常计划，
 * 但长得一模一样的两条就是配错了，会生成互相覆盖的任务。
 */
@Service
public class InsPlanService {

    private final InsPlanMapper planMapper;
    private final InsTplService tplService;
    private final InsCycleCalculator calculator;
    /**
     * 只读裸 SQL：查目标名 / 分组名 / 用户名 / 任务引用数 / 重复判定。
     * 走各自模块的 Service 会绕一圈还容易出循环依赖，这些都是单表只读。
     */
    private final JdbcTemplate jdbcTemplate;

    /** 窗口时间落库统一补零到 HH:mm，否则 "8:00" 与 "08:00" 会被判成两条不同计划 */
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    public InsPlanService(InsPlanMapper planMapper,
                          InsTplService tplService,
                          InsCycleCalculator calculator,
                          JdbcTemplate jdbcTemplate) {
        this.planMapper = planMapper;
        this.tplService = tplService;
        this.calculator = calculator;
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<InsPlanVo> page(InsPlanQuery q) {
        LambdaQueryWrapper<InsPlan> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsPlan::getName, kw).or().like(InsPlan::getRemark, kw));
        }
        w.eq(StringUtils.hasText(q.getTargetType()), InsPlan::getTargetType, q.getTargetType());
        w.eq(StringUtils.hasText(q.getCycleType()), InsPlan::getCycleType, q.getCycleType());
        w.eq(q.getTplId() != null, InsPlan::getTplId, q.getTplId());
        w.eq(q.getTargetId() != null, InsPlan::getTargetId, q.getTargetId());
        w.eq(q.getActive() != null, InsPlan::getActive, q.getActive());
        w.orderByDesc(InsPlan::getId);

        Page<InsPlan> p = planMapper.selectPage(q.toPage(), w);
        List<InsPlan> rows = p.getRecords();
        List<InsPlanVo> vos = rows.stream().map(InsPlanVo::of).collect(Collectors.toList());
        enrich(rows, vos);
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 下拉用：只返回启用的计划（手工任务挂计划、报表筛选用） */
    public List<InsPlanVo> options() {
        List<InsPlan> rows = planMapper.selectList(new LambdaQueryWrapper<InsPlan>()
                .eq(InsPlan::getActive, 1)
                .orderByAsc(InsPlan::getName));
        List<InsPlanVo> vos = rows.stream().map(InsPlanVo::of).collect(Collectors.toList());
        enrich(rows, vos);
        return vos;
    }

    public InsPlanVo detail(Long id) {
        InsPlan p = requirePlan(id);
        InsPlanVo v = InsPlanVo.of(p);
        enrich(List.of(p), List.of(v));
        return v;
    }

    // ---------------------------------------------------------------- 写入

    @Transactional
    public Long create(InsPlanSaveRequest req) {
        Normalized n = validate(req, null);
        InsPlan p = new InsPlan();
        apply(p, req, n);
        planMapper.insert(p);
        return p.getId();
    }

    @Transactional
    public void update(Long id, InsPlanSaveRequest req) {
        InsPlan p = requirePlan(id);
        Normalized n = validate(req, id);
        apply(p, req, n);
        planMapper.updateById(p);
    }

    /**
     * 已生成过任务的计划不许删 —— 删了任务上的 {@code plan_id} 就成了悬空引用，
     * 报表按计划维度统计时会凭空少一块。要停就 {@link #setActive 停用}。
     */
    @Transactional
    public void delete(Long id) {
        requirePlan(id);
        Long used = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ins_task WHERE deleted = 0 AND plan_id = ?",
                Long.class, id);
        if (used != null && used > 0) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID,
                    "该计划已生成 " + used + " 条任务，不能删除；请改为停用");
        }
        planMapper.deleteById(id);
    }

    @Transactional
    public void setActive(Long id, Integer active) {
        InsPlan p = requirePlan(id);
        p.setActive(active != null && active == 1 ? 1 : 0);
        planMapper.updateById(p);
    }

    // ---------------------------------------------------------------- 校验

    /** 校验通过后归一化的结果，写入时直接用，不再算第二遍 */
    private record Normalized(String cycleValue, String runTimes, int crossDay) {
    }

    private Normalized validate(InsPlanSaveRequest req, Long selfId) {
        String targetType = trim(req.getTargetType());
        if (!InsConstants.TARGET_TYPES.containsKey(targetType)) {
            throw bad("目标类型不合法：" + targetType);
        }
        if (InsConstants.TARGET_ASSET.equals(targetType)) {
            checkAsset(req.getTargetId());
        } else {
            checkCategory(req.getTargetId());
        }

        // 版本按「计划生效日 00:00」查 —— 允许今天建计划、明天生效，模板 v1 也是明天生效
        requireTplPublished(req.getTplId(), req.getEffectiveFrom());

        String cycleType = trim(req.getCycleType());
        if (!InsConstants.isCycleType(cycleType)) {
            throw bad("周期类型不合法：" + cycleType);
        }
        String cycleValue = normalizeCycleValue(cycleType, req.getCycleValue());

        String runTimes = normalizeRunTimes(req.getRunTimes());
        LocalTime ws = requireTime(req.getWindowStart(), "窗口开始时间");
        LocalTime we = requireTime(req.getWindowEnd(), "窗口结束时间");
        boolean crosses = !we.isAfter(ws);
        int crossDay = req.getCrossDay() != null && req.getCrossDay() == 1 ? 1 : 0;
        if (!crosses && crossDay == 1) {
            throw bad("窗口 " + req.getWindowStart() + " → " + req.getWindowEnd()
                    + " 并未跨天，请取消「跨天」勾选");
        }

        checkAssignee(req);

        if (req.getEffectiveFrom() == null) {
            throw bad("生效日期不能为空");
        }
        if (req.getEffectiveTo() != null && req.getEffectiveTo().isBefore(req.getEffectiveFrom())) {
            throw bad("失效日期不能早于生效日期");
        }
        checkRange("提前生成天数", req.getAdvanceDays(), 0, 30);
        checkRange("允许延后天数", req.getDelayDays(), 0, 30);

        checkDuplicate(req, targetType, cycleType, cycleValue, runTimes, selfId);

        // end <= start 时强制记 cross_day = 1，避免库里字段与实际窗口长期不一致
        return new Normalized(cycleValue, runTimes, crosses ? 1 : 0);
    }

    /**
     * 周期值归一化 + 校验。返回 null 表示这类周期不需要值。
     * <b>MONTH 只允许 1-28</b>：29/30/31 会在小月漏跑，宁可拦住让人改成 28。
     */
    private String normalizeCycleValue(String cycleType, String raw) {
        switch (cycleType) {
            case InsConstants.CYCLE_DAY:
            case InsConstants.CYCLE_HALF_MONTH:
                return null;

            case InsConstants.CYCLE_WEEK: {
                List<Integer> days = parseIntCsv(raw, "周几");
                if (days.isEmpty()) {
                    throw bad("每周计划必须选择周几");
                }
                for (Integer d : days) {
                    if (d < 1 || d > 7) {
                        throw bad("周几只能是 1-7（1=周一，7=周日），当前：" + d);
                    }
                }
                return join(days.stream().sorted().distinct().toList());
            }

            case InsConstants.CYCLE_MONTH: {
                Integer dom = parseInt(raw, "几号");
                if (dom == null) {
                    throw bad("每月计划必须指定日期");
                }
                if (dom < 1 || dom > InsConstants.MONTH_MAX_DAY) {
                    throw bad("每月日期只能是 1-" + InsConstants.MONTH_MAX_DAY
                            + "（29/30/31 在小月会漏跑）");
                }
                return String.valueOf(dom);
            }

            case InsConstants.CYCLE_QUARTER: {
                if (raw == null || raw.indexOf('@') < 0) {
                    throw bad("季度周期格式应为「1,4,7,10@10」：@ 前是月份，@ 后是日期");
                }
                int at = raw.indexOf('@');
                List<Integer> months = parseIntCsv(raw.substring(0, at), "季度月份");
                if (months.isEmpty()) {
                    throw bad("季度周期必须指定月份");
                }
                for (Integer m : months) {
                    if (m < 1 || m > 12) {
                        throw bad("季度月份只能是 1-12，当前：" + m);
                    }
                }
                Integer dom = parseInt(raw.substring(at + 1), "季度日期");
                if (dom == null) {
                    throw bad("季度周期 @ 之后必须是日期");
                }
                if (dom < 1 || dom > InsConstants.MONTH_MAX_DAY) {
                    throw bad("季度日期只能是 1-" + InsConstants.MONTH_MAX_DAY);
                }
                return join(months.stream().sorted().distinct().toList()) + "@" + dom;
            }

            case InsConstants.CYCLE_CUSTOM_DAYS: {
                Integer n = parseInt(raw, "间隔天数");
                if (n == null) {
                    throw bad("每 N 天计划必须填写 N");
                }
                if (n < 1 || n > 365) {
                    throw bad("间隔天数只能是 1-365，当前：" + n);
                }
                return String.valueOf(n);
            }

            default:
                throw bad("周期类型不合法：" + cycleType);
        }
    }

    /** 班次时间归一化：去空白、去重保序（下标即 slot，顺序不能乱） */
    private String normalizeRunTimes(String raw) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (StringUtils.hasText(raw)) {
            for (String s : raw.split(",")) {
                String t = s.trim();
                if (t.isEmpty()) {
                    continue;
                }
                LocalTime parsed = InsCycleCalculator.tryParseTime(t);
                if (parsed == null) {
                    throw bad("班次时间格式应为 HH:mm：" + t);
                }
                out.add(parsed.format(HH_MM));
            }
        }
        if (out.isEmpty()) {
            throw bad("至少填一个执行时间");
        }
        if (out.size() > 10) {
            throw bad("一条计划的班次不要超过 10 个，班次再多请拆成两条计划");
        }
        return String.join(",", out);
    }

    private void checkAsset(Long assetId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name, status, active FROM eqp_asset WHERE deleted = 0 AND id = ?", assetId);
        if (rows.isEmpty()) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE, "设备不存在：" + assetId);
        }
        Map<String, Object> row = rows.get(0);
        int active = row.get("active") == null ? 0 : ((Number) row.get("active")).intValue();
        String status = (String) row.get("status");
        if (active == 0) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE,
                    "设备「" + row.get("name") + "」已停用，不能建计划");
        }
        if ("SCRAPPED".equals(status)) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE,
                    "设备「" + row.get("name") + "」已报废，不能建计划");
        }
    }

    private void checkCategory(Long categoryId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name, active FROM eqp_category WHERE deleted = 0 AND id = ?", categoryId);
        if (rows.isEmpty()) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE, "设备分类不存在：" + categoryId);
        }
        Map<String, Object> row = rows.get(0);
        int active = row.get("active") == null ? 0 : ((Number) row.get("active")).intValue();
        if (active == 0) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE,
                    "分类「" + row.get("name") + "」已停用，不能建计划");
        }
    }

    private void requireTplPublished(Long tplId, LocalDate effectiveFrom) {
        if (tplId == null || effectiveFrom == null) {
            return;
        }
        Long verId = tplService.publishedVersionAt(tplId, effectiveFrom.atStartOfDay());
        if (verId == null) {
            throw new BizException(InsConstants.ERR_TPL_NO_RELEASE,
                    "模板在 " + effectiveFrom + " 还没有生效的已发布版本，先生成任务会取不到标准");
        }
    }

    private void checkAssignee(InsPlanSaveRequest req) {
        String type = trim(req.getAssigneeType());
        if (!InsConstants.ASSIGNEE_TYPES.containsKey(type)) {
            throw bad("执行人类型不合法：" + type);
        }
        switch (type) {
            case InsConstants.ASSIGN_KEEPER:
                // KEEPER 指向设备库里的 keeper_id，assignee_id 不该有值
                if (req.getAssigneeId() != null) {
                    throw bad("执行人为「设备责任人」时不要指定具体人/组，请改用兜底分组");
                }
                if (req.getFallbackGroupId() != null) {
                    requireActiveGroup(req.getFallbackGroupId());
                }
                break;
            case InsConstants.ASSIGN_USER:
                if (req.getAssigneeId() == null) {
                    throw bad("请选择执行人");
                }
                requireActiveUser(req.getAssigneeId());
                break;
            case InsConstants.ASSIGN_GROUP:
                if (req.getAssigneeId() == null) {
                    throw bad("请选择执行分组");
                }
                requireActiveGroup(req.getAssigneeId());
                break;
            default:
                break;
        }
    }

    private void requireActiveUser(Long userId) {
        Long cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND status = 1 AND id = ?",
                Long.class, userId);
        if (cnt == null || cnt == 0) {
            throw bad("执行人不存在或已停用：" + userId);
        }
    }

    private void requireActiveGroup(Long groupId) {
        Long cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ins_group WHERE deleted = 0 AND active = 1 AND id = ?",
                Long.class, groupId);
        if (cnt == null || cnt == 0) {
            throw bad("分组不存在或已停用：" + groupId);
        }
    }

    private void checkDuplicate(InsPlanSaveRequest req, String targetType, String cycleType,
                                String cycleValue, String runTimes, Long selfId) {
        Long cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ins_plan WHERE deleted = 0 AND active = 1"
                        + " AND id <> ? AND target_type = ? AND target_id = ? AND tpl_id = ?"
                        + " AND cycle_type = ? AND IFNULL(cycle_value, '') = ?"
                        + " AND window_start = ? AND window_end = ? AND run_times = ?",
                Long.class,
                selfId == null ? -1L : selfId,
                targetType, req.getTargetId(), req.getTplId(),
                cycleType, cycleValue == null ? "" : cycleValue,
                normalizeTimeText(req.getWindowStart()), normalizeTimeText(req.getWindowEnd()),
                runTimes);
        if (cnt != null && cnt > 0) {
            throw new BizException(InsConstants.ERR_PLAN_DUPLICATE,
                    "已有相同的计划（同目标、同模板、同周期、同时间窗），请直接改那条或换个周期");
        }
    }

    // ---------------------------------------------------------------- 写入辅助

    private void apply(InsPlan p, InsPlanSaveRequest req, Normalized n) {
        p.setName(trim(req.getName()));
        p.setTargetType(trim(req.getTargetType()));
        p.setTargetId(req.getTargetId());
        p.setTplId(req.getTplId());
        p.setCycleType(trim(req.getCycleType()));
        p.setCycleValue(n.cycleValue());
        p.setRunTimes(n.runTimes());
        p.setWindowStart(normalizeTimeText(req.getWindowStart()));
        p.setWindowEnd(normalizeTimeText(req.getWindowEnd()));
        p.setCrossDay(n.crossDay());
        p.setAdvanceDays(req.getAdvanceDays() == null ? 0 : req.getAdvanceDays());
        p.setDelayDays(req.getDelayDays() == null ? 0 : req.getDelayDays());
        p.setAssigneeType(trim(req.getAssigneeType()));
        p.setAssigneeId(req.getAssigneeId());
        p.setFallbackGroupId(req.getFallbackGroupId());
        p.setSkipWeekend(req.getSkipWeekend() != null && req.getSkipWeekend() == 1 ? 1 : 0);
        // P1 才有节假日；先落 0，字段留着不删
        p.setSkipHoliday(0);
        p.setEffectiveFrom(req.getEffectiveFrom());
        p.setEffectiveTo(req.getEffectiveTo());
        p.setActive(req.getActive() == null ? 1 : (req.getActive() == 1 ? 1 : 0));
        p.setRemark(req.getRemark());
    }

    private InsPlan requirePlan(Long id) {
        InsPlan p = planMapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("点检计划不存在：" + id);
        }
        return p;
    }

    // ---------------------------------------------------------------- 名称补全

    /**
     * 批量补名称。{@code tplVerNo} 逐条查 —— 与取版本同一口径（{@code publishedVersionAt}），
     * 20 条/页的索引查询代价可接受，且不会出现「列表显示 v2、生成用 v1」两套逻辑打架。
     */
    private void enrich(List<InsPlan> rows, List<InsPlanVo> vos) {
        if (rows.isEmpty()) {
            return;
        }
        Map<Long, String> tplNames = names("ins_tpl", "name",
                rows.stream().map(InsPlan::getTplId).filter(Objects::nonNull).distinct().toList());
        List<Long> groupIds = new ArrayList<>();
        rows.forEach(p -> {
            if (InsConstants.ASSIGN_GROUP.equals(p.getAssigneeType())) {
                groupIds.add(p.getAssigneeId());
            }
            groupIds.add(p.getFallbackGroupId());
        });
        Map<Long, String> groupNames = names("ins_group", "name",
                groupIds.stream().filter(Objects::nonNull).distinct().toList());
        Map<Long, String> userNames = names("sys_user", "real_name",
                rows.stream()
                        .filter(p -> InsConstants.ASSIGN_USER.equals(p.getAssigneeType()))
                        .map(InsPlan::getAssigneeId)
                        .filter(Objects::nonNull).distinct().toList());

        Map<Long, String> assetNames = names("eqp_asset", "name",
                rows.stream().filter(p -> InsConstants.TARGET_ASSET.equals(p.getTargetType()))
                        .map(InsPlan::getTargetId).filter(Objects::nonNull).distinct().toList());
        Map<Long, String> catNames = names("eqp_category", "name",
                rows.stream().filter(p -> InsConstants.TARGET_CATEGORY.equals(p.getTargetType()))
                        .map(InsPlan::getTargetId).filter(Objects::nonNull).distinct().toList());

        // 版本号：一次查完本页涉及的 verId，避免逐条再查 ver_no
        Map<Long, Integer> verNos = new HashMap<>();
        Map<Long, Long> verIdByTpl = new HashMap<>();
        for (InsPlan p : rows) {
            if (p.getTplId() != null && p.getEffectiveFrom() != null) {
                Long verId = tplService.publishedVersionAt(p.getTplId(), p.getEffectiveFrom().atStartOfDay());
                if (verId != null) {
                    verIdByTpl.put(p.getId(), verId);
                }
            }
        }
        if (!verIdByTpl.isEmpty()) {
            List<Long> verIds = verIdByTpl.values().stream().distinct().toList();
            List<Map<String, Object>> rs = jdbcTemplate.queryForList(
                    "SELECT id, ver_no FROM ins_tpl_ver WHERE id IN ("
                            + verIds.stream().map(x -> "?").collect(Collectors.joining(",")) + ")",
                    verIds.toArray());
            for (Map<String, Object> r : rs) {
                verNos.put(((Number) r.get("id")).longValue(), ((Number) r.get("ver_no")).intValue());
            }
        }

        for (int i = 0; i < rows.size(); i++) {
            InsPlan p = rows.get(i);
            InsPlanVo v = vos.get(i);
            v.setTplName(tplNames.get(p.getTplId()));
            v.setTargetName(InsConstants.TARGET_ASSET.equals(p.getTargetType())
                    ? assetNames.get(p.getTargetId())
                    : catNames.get(p.getTargetId()));
            v.setCycleText(calculator.describe(p));
            if (InsConstants.ASSIGN_USER.equals(p.getAssigneeType())) {
                v.setAssigneeName(userNames.get(p.getAssigneeId()));
            } else if (InsConstants.ASSIGN_GROUP.equals(p.getAssigneeType())) {
                v.setAssigneeName(groupNames.get(p.getAssigneeId()));
            } else {
                v.setAssigneeName("设备责任人");
            }
            v.setFallbackGroupName(groupNames.get(p.getFallbackGroupId()));
            Long verId = verIdByTpl.get(p.getId());
            v.setTplVerNo(verId == null ? null : verNos.get(verId));
        }
    }

    /** 单表按 id 批量取 name（或 real_name），表名/列名只来自本类常量，不接外部输入 */
    private Map<Long, String> names(String table, String column, List<Long> ids) {
        Map<Long, String> out = new HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return out;
        }
        String sql = "SELECT id, " + column + " AS nm FROM " + table + " WHERE id IN ("
                + ids.stream().map(x -> "?").collect(Collectors.joining(","))
                + ") AND deleted = 0";
        for (Map<String, Object> r : jdbcTemplate.queryForList(sql, ids.toArray())) {
            out.put(((Number) r.get("id")).longValue(), (String) r.get("nm"));
        }
        return out;
    }

    // ---------------------------------------------------------------- 小工具

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    private static BizException bad(String msg) {
        return new BizException(InsConstants.ERR_PARAM_INVALID, msg);
    }

    private static void checkRange(String field, Integer v, int min, int max) {
        if (v == null) {
            return;
        }
        if (v < min || v > max) {
            throw bad(field + "只能是 " + min + "-" + max + "，当前：" + v);
        }
    }

    private static LocalTime requireTime(String v, String field) {
        LocalTime t = InsCycleCalculator.tryParseTime(v);
        if (t == null) {
            throw bad(field + "格式应为 HH:mm：" + v);
        }
        return t;
    }

    /** "8:00" → "08:00"，与 run_times 的存法保持一致，否则重复判定会漏 */
    private static String normalizeTimeText(String v) {
        LocalTime t = InsCycleCalculator.tryParseTime(v);
        if (t == null) {
            return v == null ? null : v.trim();
        }
        return t.format(HH_MM);
    }

    private static List<Integer> parseIntCsv(String raw, String field) {
        List<Integer> out = new ArrayList<>();
        if (!StringUtils.hasText(raw)) {
            return out;
        }
        for (String s : raw.split(",")) {
            Integer i = parseInt(s, field);
            if (i != null) {
                out.add(i);
            }
        }
        return out;
    }

    private static Integer parseInt(String raw, String field) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            throw bad(field + "必须是整数：" + raw);
        }
    }

    private static String join(List<Integer> list) {
        return list.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /** 供生成服务复用：当前启用且未过期的计划 */
    List<InsPlan> activePlans() {
        return planMapper.selectList(new LambdaQueryWrapper<InsPlan>()
                .eq(InsPlan::getActive, 1)
                .orderByAsc(InsPlan::getId));
    }
}

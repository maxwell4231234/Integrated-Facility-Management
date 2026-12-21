package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.UserContext;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ApprovalRequest;
import com.company.pm.schedule.dto.request.CellSaveRequest;
import com.company.pm.schedule.dto.request.GenerateRequest;
import com.company.pm.schedule.dto.request.LockRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.engine.ScheduleRuleChecker;
import com.company.pm.schedule.engine.SchedulingEngine;
import com.company.pm.schedule.engine.SolveInput;
import com.company.pm.schedule.engine.SolveResult;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchLeaveRequest;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPersonPosition;
import com.company.pm.schedule.entity.SchPlan;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchLeaveRequestMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPersonPositionMapper;
import com.company.pm.schedule.mapper.SchPlanMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 排班计划（版本）与排班表：生成、板面、手工调整、锁定、校验、发布、归档、差异、导出。
 *
 * <p>版本口径：同一 (year, month) 下每个版本一条 {@code sch_plan}，version_no 单调递增；
 * 已发布版本快照不直接改，调班/变更重排通过复制成新草稿版本落地。
 */
@Service
public class SchPlanService {

    private static final int MAX_SHOWN_BLOCKERS = 200;

    private final SchPlanMapper planMapper;
    private final SchAssignmentMapper assignmentMapper;
    private final SchPersonMapper personMapper;
    private final SchPositionMapper positionMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchTeamMapper teamMapper;
    private final SchPersonPositionMapper personPositionMapper;
    private final SchLeaveRequestMapper leaveMapper;
    private final ScheduleContextService contextService;
    private final SchCoverageService coverageService;
    private final SchShiftTemplateService shiftService;
    private final SchPositionService positionService;
    private final SchTeamService teamService;
    private final SchNoticeService noticeService;
    private final com.company.pm.system.service.UserService userService;
    private final SchedulingEngine engine;
    private final ObjectMapper objectMapper;

    public SchPlanService(SchPlanMapper planMapper, SchAssignmentMapper assignmentMapper,
                          SchPersonMapper personMapper, SchPositionMapper positionMapper,
                          SchShiftTemplateMapper shiftMapper, SchTeamMapper teamMapper,
                          SchPersonPositionMapper personPositionMapper, SchLeaveRequestMapper leaveMapper,
                          ScheduleContextService contextService, SchCoverageService coverageService,
                          SchShiftTemplateService shiftService, SchPositionService positionService,
                          SchTeamService teamService, SchNoticeService noticeService,
                          com.company.pm.system.service.UserService userService,
                          @Qualifier("heuristicSchedulingEngine") SchedulingEngine engine,
                          ObjectMapper objectMapper) {
        this.planMapper = planMapper;
        this.assignmentMapper = assignmentMapper;
        this.personMapper = personMapper;
        this.positionMapper = positionMapper;
        this.shiftMapper = shiftMapper;
        this.teamMapper = teamMapper;
        this.personPositionMapper = personPositionMapper;
        this.leaveMapper = leaveMapper;
        this.contextService = contextService;
        this.coverageService = coverageService;
        this.shiftService = shiftService;
        this.positionService = positionService;
        this.teamService = teamService;
        this.noticeService = noticeService;
        this.userService = userService;
        this.engine = engine;
        this.objectMapper = objectMapper;
    }

    // ---------------------------------------------------------------- 查询

    public List<SchVos.PlanVo> list(Integer year, Integer month, String status) {
        List<SchPlan> plans = planMapper.selectList(new LambdaQueryWrapper<SchPlan>()
                .eq(year != null, SchPlan::getYear, year)
                .eq(month != null, SchPlan::getMonth, month)
                .eq(StringUtils.hasText(status), SchPlan::getStatus, status)
                .orderByDesc(SchPlan::getYear).orderByDesc(SchPlan::getMonth)
                .orderByDesc(SchPlan::getVersionNo).orderByDesc(SchPlan::getId));
        List<SchVos.PlanVo> out = new ArrayList<>();
        for (SchPlan p : plans) {
            out.add(toVo(p));
        }
        return out;
    }

    public SchVos.PlanVo detail(Long id) {
        return toVo(requirePlan(id));
    }

    public SchPlan requirePlan(Long id) {
        SchPlan p = id == null ? null : planMapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("排班版本不存在或已删除");
        }
        return p;
    }

    /** 当前生效/编辑中的版本 id：每个月取最新已发布版本 + 最新草稿/待审核版本 */
    public Set<Long> activePlanIds() {
        List<SchPlan> plans = planMapper.selectList(new LambdaQueryWrapper<SchPlan>()
                .orderByDesc(SchPlan::getYear).orderByDesc(SchPlan::getMonth).orderByDesc(SchPlan::getVersionNo)
                .orderByDesc(SchPlan::getId));
        Map<String, Long> published = new HashMap<>();
        Map<String, Long> working = new HashMap<>();
        for (SchPlan p : plans) {
            if (p.getYear() == null || p.getMonth() == null) {
                continue;
            }
            String key = p.getYear() + "-" + p.getMonth();
            if ("PUBLISHED".equals(p.getStatus())) {
                published.putIfAbsent(key, p.getId());
            } else if ("DRAFT".equals(p.getStatus()) || "PENDING".equals(p.getStatus())) {
                working.putIfAbsent(key, p.getId());
            }
        }
        Set<Long> ids = new LinkedHashSet<>(published.values());
        ids.addAll(working.values());
        return ids;
    }

    public SchPlan latestPlan(int year, int month, String status) {
        return planMapper.selectOne(new LambdaQueryWrapper<SchPlan>()
                .eq(SchPlan::getYear, year)
                .eq(SchPlan::getMonth, month)
                .eq(StringUtils.hasText(status), SchPlan::getStatus, status)
                .orderByDesc(SchPlan::getVersionNo).orderByDesc(SchPlan::getId)
                .last("LIMIT 1"));
    }

    private int nextVersion(int year, int month) {
        // 包含已逻辑删除的草稿：版本号永不复用，否则删除草稿后再生成会撞唯一索引
        return planMapper.maxVersionNo(year, month) + 1;
    }

    public List<SchAssignment> assignmentsOf(Long planId) {
        if (planId == null) {
            return new ArrayList<>();
        }
        return assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPlanId, planId)
                .orderByAsc(SchAssignment::getWorkDate).orderByAsc(SchAssignment::getId));
    }

    private SchVos.PlanVo toVo(SchPlan p) {
        SchVos.PlanVo vo = new SchVos.PlanVo();
        vo.setId(p.getId());
        vo.setName(p.getName());
        vo.setYear(p.getYear());
        vo.setMonth(p.getMonth());
        vo.setDateFrom(p.getDateFrom());
        vo.setDateTo(p.getDateTo());
        vo.setVersionNo(p.getVersionNo());
        vo.setStatus(p.getStatus());
        vo.setStatusLabel(SchConstants.label(SchConstants.PLAN_STATUS, p.getStatus()));
        vo.setParentId(p.getParentId());
        vo.setStrategy(p.getStrategy());
        vo.setSolveStatus(p.getSolveStatus());
        vo.setSoftScore(p.getSoftScore());
        vo.setGeneratedAt(p.getGeneratedAt());
        vo.setGeneratedBy(p.getGeneratedBy());
        vo.setPublishedAt(p.getPublishedAt());
        vo.setPublishedBy(p.getPublishedBy());
        vo.setRemark(p.getRemark());
        Long cnt = assignmentMapper.selectCount(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPlanId, p.getId()));
        vo.setAssignmentCount(cnt == null ? 0 : cnt.intValue());
        Map<String, Object> parsed = parseSummary(p.getSummary());
        vo.setSummary(String.valueOf(parsed.getOrDefault("text", p.getSummary() == null ? "" : p.getSummary())));
        Object gaps = parsed.get("gaps");
        if (gaps instanceof Number) {
            vo.setGapCount(((Number) gaps).intValue());
        }
        Object blockers = parsed.get("blockers");
        if (blockers instanceof Number) {
            vo.setBlockerCount(((Number) blockers).intValue());
        }
        Set<Long> userIds = new LinkedHashSet<>();
        if (p.getGeneratedBy() != null) {
            userIds.add(p.getGeneratedBy());
        }
        if (p.getPublishedBy() != null) {
            userIds.add(p.getPublishedBy());
        }
        Map<Long, String> names = userIds.isEmpty() ? Map.of() : userService.nameMap(userIds);
        vo.setGeneratedByName(p.getGeneratedBy() == null ? null : names.get(p.getGeneratedBy()));
        vo.setPublishedByName(p.getPublishedBy() == null ? null : names.get(p.getPublishedBy()));
        return vo;
    }

    private Map<String, Object> parseSummary(String summary) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!StringUtils.hasText(summary)) {
            out.put("text", "");
            return out;
        }
        String s = summary.trim();
        if (s.startsWith("{")) {
            try {
                JsonNode node = objectMapper.readTree(s);
                out.put("text", node.hasNonNull("text") ? node.get("text").asText() : "排班版本已生成");
                if (node.has("gaps") && node.get("gaps").isNumber()) {
                    out.put("gaps", node.get("gaps").asInt());
                }
                if (node.has("blockers") && node.get("blockers").isNumber()) {
                    out.put("blockers", node.get("blockers").asInt());
                }
                if (node.has("soft") && node.get("soft").isInt()) {
                    out.put("soft", node.get("soft").asInt());
                }
                return out;
            } catch (Exception ignored) {
                // 非 JSON 则按纯文本处理
            }
        }
        out.put("text", s);
        return out;
    }

    private String summaryJson(int assignments, Integer gaps, Integer blockers, Integer soft, String text) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("assignments", assignments);
        m.put("gaps", gaps);
        m.put("blockers", blockers);
        m.put("soft", soft);
        m.put("text", text);
        try {
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return text;
        }
    }

    // ---------------------------------------------------------------- 生成

    @Transactional
    public SchVos.SolveResponse generate(GenerateRequest req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        String mode = req.getMode() == null ? "FULL" : req.getMode().trim().toUpperCase();
        if (!List.of("FULL", "INCREMENTAL", "PARTIAL").contains(mode)) {
            throw BizException.param("生成模式只能是 FULL / INCREMENTAL / PARTIAL");
        }
        int year;
        int month;
        LocalDate monthStart;
        LocalDate monthEnd;
        SchPlan plan;
        if (req.getPlanId() != null) {
            plan = requirePlan(req.getPlanId());
            if (!"DRAFT".equals(plan.getStatus())) {
                throw BizException.conflict("只有草稿版本可以重新生成，当前状态："
                        + SchConstants.label(SchConstants.PLAN_STATUS, plan.getStatus()));
            }
            year = plan.getYear() == null ? LocalDate.now().getYear() : plan.getYear();
            month = plan.getMonth() == null ? LocalDate.now().getMonthValue() : plan.getMonth();
            monthStart = LocalDate.of(year, month, 1);
            monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
        } else {
            year = SchConstants.requireYear(req.getYear());
            month = SchConstants.requireMonth(req.getMonth());
            monthStart = LocalDate.of(year, month, 1);
            monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
            SchPlan draft = latestPlan(year, month, "DRAFT");
            if (draft != null) {
                plan = draft;
            } else {
                SchPlan source = latestPlan(year, month, null);
                plan = new SchPlan();
                String defaultName = year + "年" + (month < 10 ? "0" + month : month) + "月排班表";
                plan.setName(StringUtils.hasText(req.getName()) ? req.getName().trim()
                        : (source != null && StringUtils.hasText(source.getName()) ? source.getName() : defaultName));
                plan.setYear(year);
                plan.setMonth(month);
                plan.setDateFrom(monthStart);
                plan.setDateTo(monthEnd);
                plan.setVersionNo(nextVersion(year, month));
                plan.setStatus("DRAFT");
                plan.setParentId(source == null ? null : source.getId());
                plan.setStrategy(normalizeStrategy(req.getStrategy(), source == null ? null : source.getStrategy()));
                planMapper.insert(plan);
                if (source != null) {
                    copyFromSource(source.getId(), plan.getId(), "FULL".equals(mode) ? 1 : null);
                }
            }
        }
        if ("FULL".equals(mode) || "PARTIAL".equals(mode)) {
            if (StringUtils.hasText(req.getName())) {
                plan.setName(req.getName().trim());
            }
        }

        // ---- 范围与筛选 ----
        LocalDate scopeFrom = req.getScopeFrom() == null ? monthStart : req.getScopeFrom();
        LocalDate scopeTo = req.getScopeTo() == null ? monthEnd : req.getScopeTo();
        if (scopeTo.isBefore(scopeFrom)) {
            throw BizException.param("调整开始日期不能晚于结束日期");
        }
        if (scopeFrom.isBefore(monthStart)) {
            scopeFrom = monthStart;
        }
        if (scopeTo.isAfter(monthEnd)) {
            scopeTo = monthEnd;
        }
        if (scopeFrom.isAfter(monthEnd) || scopeTo.isBefore(monthStart)) {
            throw BizException.param("调整日期范围不在该排班月份内");
        }
        Set<Long> positionIds = toIdSet(req.getPositionIds());
        Set<Long> teamIds = toIdSet(req.getTeamIds());
        Set<Long> personIds = toIdSet(req.getPersonIds());

        // ---- 清理范围内未锁定排班（FULL / PARTIAL），INCREMENTAL 全部保留只补空缺 ----
        int removed = 0;
        if (!"INCREMENTAL".equals(mode)) {
            Map<Long, SchPerson> personById = loadPersonMap();
            Map<Long, SchPosition> posById = loadPositionMap();
            for (SchAssignment a : assignmentsOf(plan.getId())) {
                if (a.getLocked() != null && a.getLocked() == 1) {
                    continue;
                }
                if (inScope(a, scopeFrom, scopeTo, positionIds, teamIds, personIds, personById, posById)) {
                    assignmentMapper.deleteById(a.getId());
                    removed++;
                }
            }
        }
        List<SchAssignment> kept = assignmentsOf(plan.getId());

        // ---- 求解上下文 ----
        SolveInput in = contextService.buildContext(scopeFrom, scopeTo,
                positionIds == null ? null : new ArrayList<>(positionIds),
                teamIds == null ? null : new ArrayList<>(teamIds));
        if (personIds != null) {
            in.getPersons().removeIf(p -> !personIds.contains(p.getId()));
        }
        List<SolveInput.FixedAssignment> fixed = new ArrayList<>();
        for (SchAssignment a : kept) {
            fixed.add(toFixed(a));
        }
        in.setFixed(fixed);
        // 上月最后 7 天作为跨月连续性上下文（只参与规则校验，不抵扣覆盖需求）
        LocalDate prevTo = monthStart.minusDays(1);
        SchPlan prevPlan = latestPlan(prevTo.getYear(), prevTo.getMonthValue(), null);
        if (prevPlan != null) {
            LocalDate histFrom = prevTo.minusDays(6);
            for (SchAssignment a : assignmentsOf(prevPlan.getId())) {
                if (a.getWorkDate() != null && !a.getWorkDate().isBefore(histFrom) && !a.getWorkDate().isAfter(prevTo)) {
                    in.getHistory().add(toFixed(a));
                }
            }
        }
        applyOverrides(in, req, mode);

        SolveResult result = engine.solve(in);

        Map<Long, SchShiftTemplate> shiftById = loadShiftMap();
        int created = 0;
        for (SolveInput.AssignmentOut out : result.getAssignments()) {
            if (out.getPersonId() == null || out.getDate() == null || out.getShiftId() == null) {
                continue;
            }
            SchAssignment a = new SchAssignment();
            a.setPlanId(plan.getId());
            a.setWorkDate(out.getDate());
            a.setPositionId(out.getPositionId());
            a.setShiftId(out.getShiftId());
            a.setPersonId(out.getPersonId());
            SchShiftTemplate tpl = shiftById.get(out.getShiftId());
            a.setStartTime(out.getStartTime() != null ? out.getStartTime() : (tpl == null ? null : tpl.getStartTime()));
            a.setEndTime(out.getEndTime() != null ? out.getEndTime() : (tpl == null ? null : tpl.getEndTime()));
            a.setStatus("NORMAL");
            a.setSource("PARTIAL".equals(mode) ? "RESCHEDULE" : "AUTO");
            a.setLocked(0);
            a.setConfirmed(0);
            assignmentMapper.insert(a);
            created++;
        }
        int total = kept.size() + created;
        int gapRows = result.getUnfilled() == null ? 0 : result.getUnfilled().size();
        String modeLabel = "FULL".equals(mode) ? "全量生成" : ("INCREMENTAL".equals(mode) ? "增量补缺" : "局部重排");
        String text = modeLabel + "完成：共 " + total + " 条排班（保留 " + kept.size() + " 条 / 新增 " + created
                + " 条，清理 " + removed + " 条），缺口 " + gapRows + " 项，软得分 "
                + result.getSoftScore();
        plan.setStrategy(in.getStrategy());
        plan.setSolveStatus(result.getStatus());
        plan.setSoftScore(result.getSoftScore());
        plan.setGeneratedAt(LocalDateTime.now());
        plan.setGeneratedBy(UserContext.userId());
        if (StringUtils.hasText(req.getRemark())) {
            plan.setRemark(req.getRemark());
        }
        plan.setSummary(summaryJson(total, gapRows, null, plan.getSoftScore(), text));
        RowGuard.updated(planMapper.updateById(plan), "排班版本已被他人修改，请刷新后重试");

        SchVos.SolveResponse resp = new SchVos.SolveResponse();
        resp.setPlanId(plan.getId());
        resp.setVersionNo(plan.getVersionNo());
        resp.setYear(plan.getYear());
        resp.setMonth(plan.getMonth());
        resp.setPlanStatus(plan.getStatus());
        resp.setSolveStatus(result.getStatus());
        resp.setMode(mode);
        resp.setStrategy(in.getStrategy());
        resp.setAssignmentsCreated(created);
        resp.setKeptCount(kept.size());
        resp.setUnfilledCount(gapRows);
        if (result.getUnfilled() != null) {
            for (SolveResult.Unfilled u : result.getUnfilled()) {
                SchVos.UnfilledVo uvo = new SchVos.UnfilledVo();
                uvo.setDate(u.getDate());
                uvo.setPositionId(u.getPositionId());
                uvo.setPositionName(u.getPositionName());
                uvo.setShiftId(u.getShiftId());
                uvo.setShiftName(u.getShiftName());
                uvo.setStart(u.getStart());
                uvo.setEnd(u.getEnd());
                uvo.setRequired(u.getRequired());
                uvo.setGot(u.getGot());
                uvo.setMissing(u.getMissing());
                uvo.setReason(u.getReason());
                resp.getUnfilled().add(uvo);
            }
        }
        resp.setSoftScore(result.getSoftScore());
        resp.setSoftDetail(result.getSoftDetail() == null ? new LinkedHashMap<>() : result.getSoftDetail());
        resp.setExplanations(result.getExplanations() == null ? new ArrayList<>() : result.getExplanations());
        resp.setStats(result.getStats() == null ? new LinkedHashMap<>() : result.getStats());
        resp.setElapsedMs(result.getElapsedMs());
        resp.setSeed(in.getSeed());
        return resp;
    }

    private void applyOverrides(SolveInput in, GenerateRequest req, String mode) {
        String strategy = req.getStrategy();
        if (StringUtils.hasText(strategy)) {
            in.setStrategy(normalizeStrategy(strategy, in.getStrategy()));
        }
        if (req.getSeed() != null) {
            in.setSeed(req.getSeed());
        }
        if (req.getTimeLimitSeconds() != null) {
            if (req.getTimeLimitSeconds() < 1 || req.getTimeLimitSeconds() > 300) {
                throw BizException.param("求解时限应在 1-300 秒之间");
            }
            in.setTimeLimitSeconds(req.getTimeLimitSeconds());
        }
        in.setWeightFairness(weight(req.getWeightFairness(), in.getWeightFairness(), "公平权重"));
        in.setWeightPreference(weight(req.getWeightPreference(), in.getWeightPreference(), "偏好权重"));
        in.setWeightContinuity(weight(req.getWeightContinuity(), in.getWeightContinuity(), "连续性权重"));
        in.setWeightOvertime(weight(req.getWeightOvertime(), in.getWeightOvertime(), "工时权重"));
        in.setWeightNightRest(weight(req.getWeightNightRest(), in.getWeightNightRest(), "夜班休息权重"));
    }

    private int weight(Integer v, int def, String label) {
        if (v == null) {
            return def;
        }
        if (v < 0 || v > 100) {
            throw BizException.param(label + "应在 0-100 之间");
        }
        return v;
    }

    private String normalizeStrategy(String strategy, String fallback) {
        String s = StringUtils.hasText(strategy) ? strategy.trim().toUpperCase()
                : (StringUtils.hasText(fallback) ? fallback.trim().toUpperCase() : "BALANCE");
        if (!List.of("BALANCE", "FAIR", "PRESERVE", "COMPACT").contains(s)) {
            throw BizException.param("排班策略只能是 BALANCE / FAIR / PRESERVE / COMPACT");
        }
        return s;
    }

    private Set<Long> toIdSet(List<Long> ids) {
        if (ids == null) {
            return null;
        }
        Set<Long> set = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null) {
                set.add(id);
            }
        }
        return set.isEmpty() ? null : set;
    }

    private boolean inScope(SchAssignment a, LocalDate from, LocalDate to, Set<Long> positionIds,
                            Set<Long> teamIds, Set<Long> personIds,
                            Map<Long, SchPerson> personById, Map<Long, SchPosition> posById) {
        if (a.getWorkDate() == null || a.getWorkDate().isBefore(from) || a.getWorkDate().isAfter(to)) {
            return false;
        }
        if (positionIds != null && (a.getPositionId() == null || !positionIds.contains(a.getPositionId()))) {
            return false;
        }
        if (personIds != null && (a.getPersonId() == null || !personIds.contains(a.getPersonId()))) {
            return false;
        }
        if (teamIds != null) {
            SchPosition pos = a.getPositionId() == null ? null : posById.get(a.getPositionId());
            SchPerson per = a.getPersonId() == null ? null : personById.get(a.getPersonId());
            boolean posHit = pos != null && pos.getTeamId() != null && teamIds.contains(pos.getTeamId());
            boolean perHit = per != null && per.getTeamId() != null && teamIds.contains(per.getTeamId());
            if (!posHit && !perHit) {
                return false;
            }
        }
        return true;
    }

    private Map<Long, SchPerson> loadPersonMap() {
        Map<Long, SchPerson> map = new HashMap<>();
        for (SchPerson p : personMapper.selectList(null)) {
            map.put(p.getId(), p);
        }
        return map;
    }

    private Map<Long, SchPosition> loadPositionMap() {
        Map<Long, SchPosition> map = new HashMap<>();
        for (SchPosition p : positionMapper.selectList(null)) {
            map.put(p.getId(), p);
        }
        return map;
    }

    private Map<Long, SchShiftTemplate> loadShiftMap() {
        Map<Long, SchShiftTemplate> map = new HashMap<>();
        for (SchShiftTemplate s : shiftMapper.selectList(null)) {
            map.put(s.getId(), s);
        }
        return map;
    }

    private SolveInput.FixedAssignment toFixed(SchAssignment a) {
        SolveInput.FixedAssignment f = new SolveInput.FixedAssignment();
        f.setId(a.getId());
        f.setDate(a.getWorkDate());
        f.setPositionId(a.getPositionId());
        f.setShiftId(a.getShiftId());
        f.setPersonId(a.getPersonId());
        f.setLocked(a.getLocked() != null && a.getLocked() == 1);
        f.setStatus(a.getStatus());
        f.setSource(a.getSource());
        return f;
    }

    /** 复制源版本排班到目标版本：onlyLocked=1 只复制锁定行；null 复制全部（已确认状态重置为 0） */
    private int copyFromSource(Long sourceId, Long targetId, Integer onlyLocked) {
        int count = 0;
        for (SchAssignment src : assignmentsOf(sourceId)) {
            if (onlyLocked != null && src.getLocked() != 1) {
                continue;
            }
            SchAssignment a = new SchAssignment();
            a.setPlanId(targetId);
            a.setWorkDate(src.getWorkDate());
            a.setPositionId(src.getPositionId());
            a.setShiftId(src.getShiftId());
            a.setPersonId(src.getPersonId());
            a.setStartTime(src.getStartTime());
            a.setEndTime(src.getEndTime());
            a.setStatus(src.getStatus());
            a.setSource(src.getSource());
            a.setLocked(src.getLocked());
            a.setConfirmed(0);
            a.setRemark(src.getRemark());
            assignmentMapper.insert(a);
            count++;
        }
        return count;
    }

    /** 复制一个版本为新草稿（调班、变更重排、人工升版共用），复制全部排班 */
    @Transactional
    public SchPlan cloneAsNewDraft(SchPlan source, String strategy, String remark) {
        int year = source.getYear() == null ? LocalDate.now().getYear() : source.getYear();
        int month = source.getMonth() == null ? LocalDate.now().getMonthValue() : source.getMonth();
        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.withDayOfMonth(from.lengthOfMonth());
        SchPlan draft = new SchPlan();
        draft.setName(source.getName());
        draft.setYear(year);
        draft.setMonth(month);
        draft.setDateFrom(source.getDateFrom() == null ? from : source.getDateFrom());
        draft.setDateTo(source.getDateTo() == null ? to : source.getDateTo());
        draft.setVersionNo(nextVersion(year, month));
        draft.setStatus("DRAFT");
        draft.setParentId(source.getId());
        draft.setStrategy(StringUtils.hasText(strategy) ? strategy : source.getStrategy());
        draft.setRemark(remark);
        planMapper.insert(draft);
        copyFromSource(source.getId(), draft.getId(), null);
        return draft;
    }

    /**
     * 变更重排时「默认锁定已发布且已确认班次」（PRD 4.7 第 4 步）：
     * 源版本中 confirmed=1、未受本次变更影响（excludeKeys 不含 date|personId）、人员仍在职的排班，
     * 在草稿对应行标记 locked=1；随后局部重排只在这些行之外补位，保证已确认班次默认不被改动。
     *
     * @return 新锁定的行数
     */
    @Transactional
    public int lockConfirmedFromSource(Long sourceId, Long draftId, Set<String> excludeKeys) {
        if (sourceId == null || draftId == null) {
            return 0;
        }
        Map<Long, SchPerson> personById = loadPersonMap();
        Map<String, SchAssignment> draftRows = new HashMap<>();
        for (SchAssignment a : assignmentsOf(draftId)) {
            draftRows.put(rowKey(a), a);
        }
        int locked = 0;
        for (SchAssignment src : assignmentsOf(sourceId)) {
            if (src.getConfirmed() == null || src.getConfirmed() != 1) {
                continue;
            }
            if ("LEAVE_CONFLICT".equals(src.getStatus()) || "SWAP".equals(src.getStatus())) {
                continue;
            }
            if (src.getWorkDate() == null || src.getPersonId() == null) {
                continue;
            }
            if (excludeKeys != null && excludeKeys.contains(src.getWorkDate() + "|" + src.getPersonId())) {
                continue;
            }
            SchPerson p = personById.get(src.getPersonId());
            if (p == null || !"ACTIVE".equals(p.getEmploymentStatus())) {
                continue;
            }
            SchAssignment row = draftRows.get(rowKey(src));
            if (row == null || (row.getLocked() != null && row.getLocked() == 1)) {
                continue;
            }
            row.setLocked(1);
            row.setStatus("LOCKED");
            assignmentMapper.updateById(row);
            locked++;
        }
        return locked;
    }

    private String rowKey(SchAssignment a) {
        return a.getWorkDate() + "|" + a.getShiftId() + "|" + a.getPositionId() + "|" + a.getPersonId();
    }

    // ---------------------------------------------------------------- 校验 / 发布

    private int[] planMonth(SchPlan plan) {
        Integer year = plan.getYear();
        Integer month = plan.getMonth();
        if (year == null || month == null) {
            LocalDate base = plan.getDateFrom() != null ? plan.getDateFrom() : LocalDate.now();
            year = base.getYear();
            month = base.getMonthValue();
        }
        return new int[]{year, month};
    }

    private LocalDate[] planRange(SchPlan plan) {
        if (plan.getDateFrom() != null && plan.getDateTo() != null) {
            return new LocalDate[]{plan.getDateFrom(), plan.getDateTo()};
        }
        int[] ym = planMonth(plan);
        LocalDate from = LocalDate.of(ym[0], ym[1], 1);
        return new LocalDate[]{from, from.withDayOfMonth(from.lengthOfMonth())};
    }

    public SchVos.ValidateResultVo validate(Long planId) {
        return validateInternal(requirePlan(planId), new int[4]);
    }

    private SchVos.ValidateResultVo validateInternal(SchPlan plan, int[] statsOut) {
        LocalDate[] range = planRange(plan);
        LocalDate from = range[0];
        LocalDate to = range[1];
        List<SchAssignment> assignments = assignmentsOf(plan.getId());
        SolveInput in = contextService.buildContext(from, to, null, null);
        ScheduleRuleChecker checker = new ScheduleRuleChecker(in);
        Map<Long, SolveInput.PersonIn> personMap = new HashMap<>();
        for (SolveInput.PersonIn p : in.getPersons()) {
            personMap.put(p.getId(), p);
        }
        Map<Long, SolveInput.PositionIn> posMap = new HashMap<>();
        for (SolveInput.PositionIn p : in.getPositions()) {
            posMap.put(p.getId(), p);
        }
        Map<Long, SolveInput.ShiftIn> shiftMap = new HashMap<>();
        for (SolveInput.ShiftIn s : in.getShifts()) {
            shiftMap.put(s.getId(), s);
        }
        SchVos.ValidateResultVo vo = new SchVos.ValidateResultVo();
        vo.setPlanId(plan.getId());

        Map<String, Integer> gotMap = new HashMap<>();
        Map<Long, List<ScheduleRuleChecker.Occ>> occByPerson = new HashMap<>();
        Map<Long, ScheduleRuleChecker.Occ> occByAssign = new HashMap<>();
        for (SchAssignment a : assignments) {
            gotMap.merge(a.getWorkDate() + "|" + a.getPositionId() + "|" + a.getShiftId(), 1, Integer::sum);
            SolveInput.ShiftIn sh = shiftMap.get(a.getShiftId());
            if (sh == null || a.getWorkDate() == null || a.getPositionId() == null || a.getPersonId() == null) {
                continue;
            }
            ScheduleRuleChecker.Occ o = checker.occ(a.getWorkDate(), sh, a.getPositionId(), a.getPersonId());
            occByPerson.computeIfAbsent(a.getPersonId(), k -> new ArrayList<>()).add(o);
            occByAssign.put(a.getId(), o);
        }

        Set<String> seen = new HashSet<>();
        int blockerTotal = 0;
        Set<String> warnSeen = new HashSet<>();
        List<SchVos.ValidationCheck> blockers = new ArrayList<>();
        List<SchVos.ValidationCheck> warnings = new ArrayList<>();

        // ---- 硬约束 / 软约束逐条排班检查 ----
        for (SchAssignment a : assignments) {
            SolveInput.PersonIn pin = personMap.get(a.getPersonId());
            SolveInput.PositionIn pos = posMap.get(a.getPositionId());
            SolveInput.ShiftIn sh = shiftMap.get(a.getShiftId());
            if (pin == null || pos == null || sh == null) {
                blockerTotal++;
                String msg = a.getWorkDate() + " 排班引用了不存在或未启用的人员/岗位/班次（记录 #" + a.getId() + "）";
                if (seen.add("DATA|" + msg) && blockers.size() < MAX_SHOWN_BLOCKERS) {
                    blockers.add(new SchVos.ValidationCheck("DATA", "排班数据缺失", false, true, msg));
                }
                continue;
            }
            List<ScheduleRuleChecker.Occ> occs = new ArrayList<>();
            for (ScheduleRuleChecker.Occ o : occByPerson.getOrDefault(a.getPersonId(), List.of())) {
                if (o != occByAssign.get(a.getId())) {
                    occs.add(o);
                }
            }
            List<ScheduleRuleChecker.Violation> vs = checker.check(pin, pos, sh, a.getWorkDate(), occs);
            for (ScheduleRuleChecker.Violation v : vs) {
                String msg = a.getWorkDate() + " " + pin.getName() + " / " + pos.getName() + " / "
                        + sh.getName() + "：" + v.getMessage();
                if (v.isHard()) {
                    blockerTotal++;
                    String key = "RULE|" + v.getCode() + "|" + a.getWorkDate() + "|" + pin.getName() + "|" + v.getMessage();
                    if (seen.add(key) && blockers.size() < MAX_SHOWN_BLOCKERS) {
                        blockers.add(new SchVos.ValidationCheck("RULE_" + v.getCode(), v.getLabel(), false, true, msg));
                    }
                } else {
                    String key = "SOFT|" + v.getCode() + "|" + a.getWorkDate() + "|" + pin.getName();
                    if (warnSeen.add(key) && warnings.size() < MAX_SHOWN_BLOCKERS) {
                        warnings.add(new SchVos.ValidationCheck("RULE_" + v.getCode(), v.getLabel(), false, false, msg));
                    }
                }
            }
        }

        // ---- 覆盖人数 ----
        int gapRows = 0;
        for (SolveInput.CoverageIn c : in.getCoverages()) {
            int got = gotMap.getOrDefault(c.getDate() + "|" + c.getPositionId() + "|" + c.getShiftId(), 0);
            int min = c.getMinCount() == null ? 0 : c.getMinCount();
            int max = c.getMaxCount() == null ? 0 : c.getMaxCount();
            SolveInput.PositionIn pos = posMap.get(c.getPositionId());
            SolveInput.ShiftIn sh = shiftMap.get(c.getShiftId());
            String posName = pos == null ? ("岗位#" + c.getPositionId()) : pos.getName();
            String shiftName = sh == null ? ("班次#" + c.getShiftId()) : sh.getName();
            if (got < min) {
                gapRows++;
                blockerTotal++;
                String msg = c.getDate() + " " + posName + " / " + shiftName + " 需 " + min + " 人，实到 " + got
                        + " 人，缺 " + (min - got) + " 人";
                if (seen.add("COVERAGE|" + msg) && blockers.size() < MAX_SHOWN_BLOCKERS) {
                    blockers.add(new SchVos.ValidationCheck("COVERAGE", "覆盖人数不足", false, true, msg));
                }
            } else if (max > 0 && got > max) {
                String msg = c.getDate() + " " + posName + " / " + shiftName + " 上限 " + max + " 人，实到 " + got + " 人";
                if (warnSeen.add("OVER|" + msg)) {
                    warnings.add(new SchVos.ValidationCheck("OVERSTAFF", "超出最大人数", false, false, msg));
                }
            }
        }

        vo.setBlockers(blockers);
        vo.setWarnings(warnings);
        boolean passed = blockerTotal == 0;
        vo.setPassed(passed);
        int hardRuleCount = Math.max(0, blockerTotal - gapRows);
        String summary;
        if (passed) {
            summary = "校验通过：共 " + assignments.size() + " 条排班，覆盖需求 " + in.getCoverages().size()
                    + " 项全部满足" + (warnings.isEmpty() ? "" : "；软约束提醒 " + warnings.size() + " 项");
        } else {
            summary = "校验未通过：硬约束违规 " + hardRuleCount + " 项，覆盖缺口 " + gapRows + " 项，共阻断 "
                    + blockerTotal + " 项" + (warnings.isEmpty() ? "" : "；另有软提醒 " + warnings.size() + " 项");
            if (blockerTotal > blockers.size()) {
                summary += "（仅展示前 " + blockers.size() + " 项）";
            }
        }
        vo.setSummary(summary);
        if (statsOut != null && statsOut.length >= 4) {
            statsOut[0] = assignments.size();
            statsOut[1] = gapRows;
            statsOut[2] = blockerTotal;
            statsOut[3] = warnings.size();
        }
        return vo;
    }

    @Transactional
    public SchVos.ValidateResultVo publish(Long planId, String remark) {
        SchPlan plan = requirePlan(planId);
        if ("PUBLISHED".equals(plan.getStatus())) {
            throw BizException.conflict("该版本已发布，如需调整请生成新草稿版本");
        }
        if ("ARCHIVED".equals(plan.getStatus())) {
            throw BizException.conflict("已归档版本不可发布");
        }
        int[] stats = new int[4];
        SchVos.ValidateResultVo v = validateInternal(plan, stats);
        if (!Boolean.TRUE.equals(v.getPassed())) {
            StringBuilder sb = new StringBuilder("发布校验未通过，禁止发布：").append(v.getSummary());
            if (!v.getBlockers().isEmpty()) {
                sb.append("。首项：").append(v.getBlockers().get(0).getMessage());
            }
            throw BizException.param(sb.toString());
        }
        // 旧已发布版本归档
        for (SchPlan old : planMapper.selectList(new LambdaQueryWrapper<SchPlan>()
                .eq(SchPlan::getYear, plan.getYear())
                .eq(SchPlan::getMonth, plan.getMonth())
                .eq(SchPlan::getStatus, "PUBLISHED")
                .ne(SchPlan::getId, planId))) {
            old.setStatus("ARCHIVED");
            planMapper.updateById(old);
        }
        plan.setStatus("PUBLISHED");
        plan.setPublishedAt(LocalDateTime.now());
        plan.setPublishedBy(UserContext.userId());
        if (StringUtils.hasText(remark)) {
            plan.setRemark(remark);
        }
        plan.setSummary(summaryJson(stats[0], stats[1], stats[2], stats[3], v.getSummary()));
        RowGuard.updated(planMapper.updateById(plan), "排班版本已被他人修改，请刷新后重试");

        // 站内信通知已排班人员
        Map<Long, Integer> perPerson = new HashMap<>();
        for (SchAssignment a : assignmentsOf(planId)) {
            if (a.getPersonId() != null) {
                perPerson.merge(a.getPersonId(), 1, Integer::sum);
            }
        }
        LocalDate[] range = planRange(plan);
        String period = range[0] + " ~ " + range[1];
        for (Map.Entry<Long, Integer> e : perPerson.entrySet()) {
            try {
                noticeService.sendToPerson(e.getKey(), "PUBLISH",
                        "排班已发布：" + plan.getName(),
                        "排班周期 " + period + "，您共有 " + e.getValue() + " 个班次，请在员工自助页查看并确认。",
                        "PLAN", planId);
            } catch (Exception ignored) {
                // 通知失败不影响发布
            }
        }
        return v;
    }

    @Transactional
    public void submitReview(Long planId) {
        SchPlan plan = requirePlan(planId);
        if (!"DRAFT".equals(plan.getStatus())) {
            throw BizException.conflict("只有草稿版本可以提交审核，当前状态："
                    + SchConstants.label(SchConstants.PLAN_STATUS, plan.getStatus()));
        }
        plan.setStatus("PENDING");
        RowGuard.updated(planMapper.updateById(plan), "排班版本已被他人修改，请刷新后重试");
    }

    @Transactional
    public SchVos.ValidateResultVo approve(Long planId, ApprovalRequest req) {
        SchPlan plan = requirePlan(planId);
        if (!"PENDING".equals(plan.getStatus())) {
            throw BizException.conflict("只有待审核版本可以审核，当前状态："
                    + SchConstants.label(SchConstants.PLAN_STATUS, plan.getStatus()));
        }
        boolean approved = req != null && Boolean.TRUE.equals(req.getApproved());
        if (approved) {
            return publish(planId, req == null ? null : req.getRemark());
        }
        String remark = req == null ? null : req.getRemark();
        plan.setStatus("DRAFT");
        if (StringUtils.hasText(remark)) {
            plan.setRemark("审核驳回：" + remark.trim());
        }
        RowGuard.updated(planMapper.updateById(plan), "排班版本已被他人修改，请刷新后重试");
        SchVos.ValidateResultVo v = new SchVos.ValidateResultVo();
        v.setPlanId(planId);
        v.setPassed(false);
        v.setSummary("审核驳回，已退回草稿" + (StringUtils.hasText(remark) ? "：" + remark.trim() : ""));
        return v;
    }

    @Transactional
    public void archive(Long planId) {
        SchPlan plan = requirePlan(planId);
        if (!"PUBLISHED".equals(plan.getStatus())) {
            throw BizException.conflict("只有已发布版本可以归档，当前状态："
                    + SchConstants.label(SchConstants.PLAN_STATUS, plan.getStatus()));
        }
        plan.setStatus("ARCHIVED");
        RowGuard.updated(planMapper.updateById(plan), "排班版本已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long planId) {
        SchPlan plan = requirePlan(planId);
        if ("PUBLISHED".equals(plan.getStatus()) || "ARCHIVED".equals(plan.getStatus())) {
            throw BizException.conflict("已发布或已归档版本不可删除");
        }
        assignmentMapper.delete(new LambdaQueryWrapper<SchAssignment>().eq(SchAssignment::getPlanId, planId));
        planMapper.deleteById(planId);
    }

    // ---------------------------------------------------------------- 排班板面

    public SchVos.BoardVo board(Long planId, Integer year, Integer month, Long teamId, Long positionId,
                                Long personId, String status) {
        SchVos.BoardVo vo = new SchVos.BoardVo();
        SchPlan plan = null;
        if (planId != null) {
            plan = planMapper.selectById(planId);
        } else {
            int y = SchConstants.requireYear(year);
            int m = SchConstants.requireMonth(month);
            plan = latestPlan(y, m, StringUtils.hasText(status) ? status.trim().toUpperCase() : null);
            vo.setYear(y);
            vo.setMonth(m);
        }
        if (plan != null) {
            vo.setPlan(toVo(plan));
            int[] ym = planMonth(plan);
            vo.setYear(ym[0]);
            vo.setMonth(ym[1]);
        } else if (vo.getYear() == null) {
            vo.setYear(year == null ? LocalDate.now().getYear() : year);
            vo.setMonth(month == null ? LocalDate.now().getMonthValue() : month);
        }
        int y = vo.getYear();
        int m = vo.getMonth();
        LocalDate from = LocalDate.of(y, m, 1);
        LocalDate to = from.withDayOfMonth(from.lengthOfMonth());

        // ---- 日期头 + 节假日 ----
        Map<LocalDate, String> holidayType = new HashMap<>();
        Map<LocalDate, String> holidayName = new HashMap<>();
        for (SchCoverageService.SchHolidayMapperAccess.Holiday h : coverageService.loadHolidays(from, to)) {
            holidayType.put(h.date(), h.type());
            if (h.name() != null) {
                holidayName.put(h.date(), h.name());
            }
        }
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            SchVos.BoardDayVo day = new SchVos.BoardDayVo();
            day.setDate(d);
            day.setDay(d.getDayOfMonth());
            day.setWeekdayLabel(SchConstants.weekdayCn(d.getDayOfWeek().getValue()));
            String dt = coverageService.dayType(d, holidayType);
            day.setWeekend("WEEKEND".equals(dt));
            day.setHoliday("HOLIDAY".equals(dt));
            day.setHolidayName(holidayName.get(d));
            vo.getDays().add(day);
        }

        // ---- 基础资料 ----
        List<SchVos.ShiftVo> shifts = shiftService.list(true);
        vo.setShifts(shifts);
        Map<Long, SchVos.ShiftVo> shiftVoMap = new HashMap<>();
        for (SchVos.ShiftVo s : shifts) {
            shiftVoMap.put(s.getId(), s);
        }
        Map<Long, SchShiftTemplate> shiftEntities = loadShiftMap();
        Map<Long, SchPosition> posEntities = loadPositionMap();
        Map<Long, SchTeam> teamEntities = new HashMap<>();
        for (SchTeam t : teamMapper.selectList(null)) {
            teamEntities.put(t.getId(), t);
        }
        List<SchVos.PositionVo> positions = positionService.list(false, null, 1);
        if (teamId != null) {
            positions.removeIf(p -> !Objects.equals(p.getTeamId(), teamId));
        }
        vo.setPositions(positions);
        vo.setTeams(teamService.list());

        // ---- 排班数据 ----
        List<SchAssignment> assignments = plan == null ? new ArrayList<>() : assignmentsOf(plan.getId());
        Map<String, Integer> gotMap = new HashMap<>();
        Map<Long, List<SchAssignment>> byPerson = new HashMap<>();
        Map<Long, Set<LocalDate>> workedDates = new HashMap<>();
        for (SchAssignment a : assignments) {
            if (a.getWorkDate() == null || a.getWorkDate().isBefore(from) || a.getWorkDate().isAfter(to)) {
                continue;
            }
            gotMap.merge(a.getWorkDate() + "|" + a.getPositionId() + "|" + a.getShiftId(), 1, Integer::sum);
            if (a.getPersonId() != null) {
                byPerson.computeIfAbsent(a.getPersonId(), k -> new ArrayList<>()).add(a);
                if (a.getWorkDate() != null) {
                    workedDates.computeIfAbsent(a.getPersonId(), k -> new HashSet<>()).add(a.getWorkDate());
                }
            }
        }
        // 请假天数
        Map<Long, Set<LocalDate>> leaveDates = new HashMap<>();
        for (SchLeaveRequest lv : leaveMapper.selectList(new LambdaQueryWrapper<SchLeaveRequest>()
                .eq(SchLeaveRequest::getStatus, "APPROVED")
                .le(SchLeaveRequest::getStartDate, to)
                .ge(SchLeaveRequest::getEndDate, from))) {
            if (lv.getPersonId() == null || lv.getStartDate() == null || lv.getEndDate() == null) {
                continue;
            }
            LocalDate s = lv.getStartDate().isBefore(from) ? from : lv.getStartDate();
            LocalDate e = lv.getEndDate().isAfter(to) ? to : lv.getEndDate();
            for (LocalDate d = s; !d.isAfter(e); d = d.plusDays(1)) {
                leaveDates.computeIfAbsent(lv.getPersonId(), k -> new HashSet<>()).add(d);
            }
        }
        // 人员岗位关系（岗位筛选）
        Map<Long, Set<Long>> personPositions = new HashMap<>();
        for (SchPersonPosition pp : personPositionMapper.selectList(null)) {
            personPositions.computeIfAbsent(pp.getPersonId(), k -> new HashSet<>()).add(pp.getPositionId());
        }
        Set<Long> assignedPersonIds = byPerson.keySet();
        List<SchPerson> persons = new ArrayList<>();
        for (SchPerson p : personMapper.selectList(null)) {
            boolean active = p.getActive() == null || p.getActive() == 1;
            if (!active && !assignedPersonIds.contains(p.getId())) {
                continue;
            }
            if (teamId != null && !Objects.equals(teamId, p.getTeamId())) {
                continue;
            }
            if (personId != null && !Objects.equals(personId, p.getId())) {
                continue;
            }
            if (positionId != null) {
                boolean holds = Objects.equals(positionId, p.getPrimaryPositionId())
                        || personPositions.getOrDefault(p.getId(), Set.of()).contains(positionId);
                if (!holds) {
                    continue;
                }
            }
            persons.add(p);
        }
        persons.sort((a, b) -> {
            int ta = a.getTeamId() == null ? Integer.MAX_VALUE : a.getTeamId().intValue();
            int tb = b.getTeamId() == null ? Integer.MAX_VALUE : b.getTeamId().intValue();
            if (ta != tb) {
                return Integer.compare(ta, tb);
            }
            int sa = a.getSortNo() == null ? 0 : a.getSortNo();
            int sb = b.getSortNo() == null ? 0 : b.getSortNo();
            if (sa != sb) {
                return Integer.compare(sa, sb);
            }
            long ia = a.getId() == null ? 0 : a.getId();
            long ib = b.getId() == null ? 0 : b.getId();
            return Long.compare(ia, ib);
        });
        for (SchPerson p : persons) {
            SchVos.BoardRowVo row = new SchVos.BoardRowVo();
            row.setPersonId(p.getId());
            row.setPersonName(p.getName());
            row.setStaffNo(p.getStaffNo());
            row.setTeamId(p.getTeamId());
            SchTeam team = p.getTeamId() == null ? null : teamEntities.get(p.getTeamId());
            row.setTeamName(team == null ? null : team.getName());
            row.setPrimaryPositionId(p.getPrimaryPositionId());
            SchPosition primary = p.getPrimaryPositionId() == null ? null : posEntities.get(p.getPrimaryPositionId());
            row.setPositionName(primary == null ? null : primary.getName());
            row.setEmploymentStatus(p.getEmploymentStatus());
            row.setWorkDays(workedDates.getOrDefault(p.getId(), Set.of()).size());
            double hours = 0;
            int nightDays = 0;
            for (SchAssignment a : byPerson.getOrDefault(p.getId(), List.of())) {
                SchShiftTemplate tpl = shiftEntities.get(a.getShiftId());
                if (tpl != null) {
                    hours += ScheduleContextService.hoursOf(tpl);
                    if (tpl.getNight() != null && tpl.getNight() == 1) {
                        nightDays++;
                    }
                }
                String key = a.getWorkDate() == null ? null : a.getWorkDate().toString();
                if (key == null) {
                    continue;
                }
                SchVos.CellVo cell = toCell(a, shiftVoMap, posEntities);
                SchVos.CellVo exist = row.getCells().get(key);
                if (exist == null || earlier(cell, exist)) {
                    row.getCells().put(key, cell);
                }
            }
            row.setHours(BigDecimal.valueOf(hours).setScale(2, RoundingMode.HALF_UP));
            row.setNightDays(nightDays);
            row.setLeaveDays(leaveDates.getOrDefault(p.getId(), Set.of()).size());
            vo.getRows().add(row);
        }

        // ---- 覆盖统计 ----
        Set<Long> coverPosFilter = positionId == null ? null : Set.of(positionId);
        Map<Long, SchPosition> posMapAll = posEntities;
        for (SchCoverageService.Expanded e : coverageService.expand(from, to, coverPosFilter)) {
            if (teamId != null) {
                SchPosition p = posMapAll.get(e.getPositionId());
                if (p == null || !Objects.equals(p.getTeamId(), teamId)) {
                    continue;
                }
            }
            SchVos.CoverageVo cv = new SchVos.CoverageVo();
            cv.setDate(e.getDate());
            cv.setPositionId(e.getPositionId());
            SchPosition pos = posMapAll.get(e.getPositionId());
            cv.setPositionName(pos == null ? ("岗位#" + e.getPositionId()) : pos.getName());
            cv.setShiftId(e.getShiftId());
            SchShiftTemplate tpl = shiftEntities.get(e.getShiftId());
            SchVos.ShiftVo svo = shiftVoMap.get(e.getShiftId());
            if (tpl != null) {
                cv.setShiftName(tpl.getName());
                cv.setShiftShortName(tpl.getShortName());
                cv.setShiftColor(tpl.getColor());
            }
            cv.setTimeLabel(svo == null ? null : svo.getTimeLabel());
            cv.setMinCount(e.getMinCount());
            cv.setMaxCount(e.getMaxCount());
            int got = gotMap.getOrDefault(e.getDate() + "|" + e.getPositionId() + "|" + e.getShiftId(), 0);
            cv.setGot(got);
            cv.setGap(e.getMinCount() - got);
            if (got < e.getMinCount()) {
                cv.setStatus("SHORT");
            } else if (e.getMaxCount() > 0 && got > e.getMaxCount()) {
                cv.setStatus("OVER");
            } else {
                cv.setStatus("OK");
            }
            vo.getCoverages().add(cv);
            if (!"OK".equals(cv.getStatus())) {
                vo.getGaps().add(cv);
            }
        }
        // ---- 汇总 ----
        Map<String, Object> stats = new LinkedHashMap<>();
        int totalAssignments = 0;
        for (List<SchAssignment> l : byPerson.values()) {
            totalAssignments += l.size();
        }
        long shortRows = vo.getCoverages().stream().filter(c -> "SHORT".equals(c.getStatus())).count();
        long overRows = vo.getCoverages().stream().filter(c -> "OVER".equals(c.getStatus())).count();
        stats.put("assignments", totalAssignments);
        stats.put("persons", vo.getRows().size());
        stats.put("demandSlots", vo.getCoverages().size());
        stats.put("shortages", shortRows);
        stats.put("overstaff", overRows);
        stats.put("gaps", vo.getGaps().size());
        stats.put("planStatus", plan == null ? null : plan.getStatus());
        stats.put("planId", plan == null ? null : plan.getId());
        vo.setStats(stats);
        return vo;
    }

    private boolean earlier(SchVos.CellVo a, SchVos.CellVo b) {
        String ta = a.getTimeLabel() == null ? "" : a.getTimeLabel();
        String tb = b.getTimeLabel() == null ? "" : b.getTimeLabel();
        int c = ta.compareTo(tb);
        if (c != 0) {
            return c < 0;
        }
        long ia = a.getId() == null ? 0 : a.getId();
        long ib = b.getId() == null ? 0 : b.getId();
        return ia < ib;
    }

    private SchVos.CellVo toCell(SchAssignment a, Map<Long, SchVos.ShiftVo> shiftVoMap,
                                 Map<Long, SchPosition> posEntities) {
        SchVos.CellVo c = new SchVos.CellVo();
        c.setId(a.getId());
        c.setShiftId(a.getShiftId());
        SchVos.ShiftVo s = a.getShiftId() == null ? null : shiftVoMap.get(a.getShiftId());
        if (s != null) {
            c.setShiftName(s.getName());
            c.setShortName(s.getShortName());
            c.setColor(s.getColor());
            c.setTimeLabel(s.getTimeLabel());
        } else {
            c.setShiftName("班次#" + a.getShiftId());
        }
        c.setPositionId(a.getPositionId());
        SchPosition p = a.getPositionId() == null ? null : posEntities.get(a.getPositionId());
        c.setPositionName(p == null ? null : p.getName());
        c.setStatus(a.getStatus());
        c.setStatusLabel(SchConstants.label(SchConstants.ASSIGN_STATUS, a.getStatus()));
        c.setSource(a.getSource());
        c.setSourceLabel(SchConstants.label(SchConstants.SOURCES, a.getSource()));
        c.setLocked(a.getLocked());
        c.setConfirmed(a.getConfirmed());
        c.setRemark(a.getRemark());
        return c;
    }

    // ---------------------------------------------------------------- 手工调整 / 锁定

    @Transactional
    public Map<String, Object> saveCell(CellSaveRequest req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        if (req.getPersonId() == null) {
            throw BizException.param("请选择排班人员");
        }
        SchPlan plan;
        int year;
        int month;
        if (req.getPlanId() != null) {
            plan = requirePlan(req.getPlanId());
            int[] ym = planMonth(plan);
            year = ym[0];
            month = ym[1];
        } else {
            year = SchConstants.requireYear(req.getYear());
            month = SchConstants.requireMonth(req.getMonth());
            plan = latestPlan(year, month, "DRAFT");
            if (plan == null) {
                plan = createManualDraft(year, month);
            }
        }
        if (!"DRAFT".equals(plan.getStatus())) {
            throw BizException.conflict("只有草稿版本可以手工调整，当前状态："
                    + SchConstants.label(SchConstants.PLAN_STATUS, plan.getStatus()) + "，请先生成新草稿版本");
        }
        LocalDate monthStart = LocalDate.of(year, month, 1);
        LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
        LocalDate date = req.getDate();
        if (date == null) {
            if (req.getDay() == null) {
                throw BizException.param("请提供排班日期");
            }
            if (req.getDay() < 1 || req.getDay() > monthStart.lengthOfMonth()) {
                throw BizException.param("日期不合法：该月没有第 " + req.getDay() + " 天");
            }
            date = LocalDate.of(year, month, req.getDay());
        }
        if (date.isBefore(monthStart) || date.isAfter(monthEnd)) {
            throw BizException.param("排班日期不在该版本月份内：" + date);
        }
        SchPerson person = personMapper.selectById(req.getPersonId());
        if (person == null) {
            throw BizException.notFound("排班人员不存在");
        }
        List<SchAssignment> existing = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPlanId, plan.getId())
                .eq(SchAssignment::getPersonId, req.getPersonId())
                .eq(SchAssignment::getWorkDate, date));
        for (SchAssignment a : existing) {
            if (a.getLocked() != null && a.getLocked() == 1) {
                throw BizException.conflict("该格已锁定，请先解锁后再调整（" + date + " " + person.getName() + "）");
            }
        }
        // 置休 / 清除
        if (req.getShiftId() == null) {
            for (SchAssignment a : existing) {
                assignmentMapper.deleteById(a.getId());
            }
            if (!existing.isEmpty()) {
                markSummaryStale(plan, "已手工置休：" + date + " " + person.getName());
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", null);
            out.put("cleared", existing.size());
            out.put("softHints", new ArrayList<>());
            out.put("message", existing.isEmpty() ? "该格原本为空" : "已置休/清除排班");
            return out;
        }
        SchShiftTemplate shift = shiftMapper.selectById(req.getShiftId());
        if (shift == null || (shift.getActive() != null && shift.getActive() != 1)) {
            throw BizException.param("班次模板不存在或已停用");
        }
        Long positionId = req.getPositionId() != null ? req.getPositionId() : person.getPrimaryPositionId();
        if (positionId == null) {
            throw BizException.param("人员未设置主岗位，请指定岗位");
        }
        SchPosition position = positionMapper.selectById(positionId);
        if (position == null) {
            throw BizException.param("岗位不存在：" + positionId);
        }
        // 规则校验（用与求解/发布同一份检查器）
        SolveInput in = contextService.buildContext(monthStart, monthEnd, null, null);
        ScheduleRuleChecker checker = new ScheduleRuleChecker(in);
        SolveInput.PersonIn pin = null;
        for (SolveInput.PersonIn p : in.getPersons()) {
            if (Objects.equals(p.getId(), person.getId())) {
                pin = p;
                break;
            }
        }
        if (pin == null) {
            throw BizException.param("人员「" + person.getName() + "」未启用或已离职/停用，不可排班");
        }
        SolveInput.PositionIn posIn = null;
        for (SolveInput.PositionIn p : in.getPositions()) {
            if (Objects.equals(p.getId(), positionId)) {
                posIn = p;
                break;
            }
        }
        SolveInput.ShiftIn shiftIn = null;
        for (SolveInput.ShiftIn s : in.getShifts()) {
            if (Objects.equals(s.getId(), shift.getId())) {
                shiftIn = s;
                break;
            }
        }
        if (posIn == null || shiftIn == null) {
            throw BizException.param("岗位或班次不在当前排班配置中");
        }
        Set<Long> existingIds = new HashSet<>();
        for (SchAssignment a : existing) {
            existingIds.add(a.getId());
        }
        List<ScheduleRuleChecker.Occ> occs = new ArrayList<>();
        for (SchAssignment a : assignmentsOf(plan.getId())) {
            if (existingIds.contains(a.getId()) || !Objects.equals(a.getPersonId(), person.getId())) {
                continue;
            }
            SolveInput.ShiftIn sh = checker.shift(a.getShiftId());
            if (sh != null && a.getWorkDate() != null && a.getPositionId() != null) {
                occs.add(checker.occ(a.getWorkDate(), sh, a.getPositionId(), person.getId()));
            }
        }
        List<ScheduleRuleChecker.Violation> vs = checker.check(pin, posIn, shiftIn, date, occs);
        List<ScheduleRuleChecker.Violation> hard = ScheduleRuleChecker.hardOnly(vs);
        if (!hard.isEmpty()) {
            StringBuilder sb = new StringBuilder("不满足排班规则：");
            int n = 0;
            for (ScheduleRuleChecker.Violation v : hard) {
                if (n++ > 0) {
                    sb.append("；");
                }
                sb.append(v.getLabel()).append(" - ").append(v.getMessage());
            }
            throw BizException.param(sb.toString());
        }
        List<String> softHints = new ArrayList<>();
        for (ScheduleRuleChecker.Violation v : ScheduleRuleChecker.softOnly(vs)) {
            softHints.add(v.getLabel() + "：" + v.getMessage());
        }
        for (SchAssignment a : existing) {
            assignmentMapper.deleteById(a.getId());
        }
        boolean lockNow = Boolean.TRUE.equals(req.getLocked());
        SchAssignment a = new SchAssignment();
        a.setPlanId(plan.getId());
        a.setWorkDate(date);
        a.setPositionId(positionId);
        a.setShiftId(shift.getId());
        a.setPersonId(person.getId());
        a.setStartTime(shift.getStartTime());
        a.setEndTime(shift.getEndTime());
        a.setStatus(lockNow ? "LOCKED" : "NORMAL");
        a.setSource("MANUAL");
        a.setLocked(lockNow ? 1 : 0);
        a.setConfirmed(0);
        a.setRemark(req.getRemark());
        assignmentMapper.insert(a);
        markSummaryStale(plan, "已手工调整：" + date + " " + person.getName() + " / " + shift.getName());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", a.getId());
        out.put("cleared", existing.size());
        out.put("softHints", softHints);
        out.put("message", softHints.isEmpty() ? "已保存" : "已保存，存在软约束提示");
        return out;
    }

    /** 无草稿时手工调整：基于最新版本复制出一个新草稿（对称「通过后生成新版本」） */
    private SchPlan createManualDraft(int year, int month) {
        SchPlan source = latestPlan(year, month, null);
        if (source != null) {
            return cloneAsNewDraft(source, source.getStrategy(), "手工调整生成新草稿");
        }
        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.withDayOfMonth(from.lengthOfMonth());
        SchPlan p = new SchPlan();
        p.setName(year + "年" + (month < 10 ? "0" + month : month) + "月排班表");
        p.setYear(year);
        p.setMonth(month);
        p.setDateFrom(from);
        p.setDateTo(to);
        p.setVersionNo(1);
        p.setStatus("DRAFT");
        p.setStrategy("BALANCE");
        planMapper.insert(p);
        return p;
    }

    /** 外部业务（请假批准标记冲突等）改动排班后，把版本摘要标记为待重新校验 */
    public void markStale(Long planId, String action) {
        SchPlan plan = planMapper.selectById(planId);
        if (plan != null) {
            markSummaryStale(plan, action);
        }
    }

    private void markSummaryStale(SchPlan plan, String action) {
        SchPlan fresh = planMapper.selectById(plan.getId());
        if (fresh == null) {
            return;
        }
        Long cnt = assignmentMapper.selectCount(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPlanId, plan.getId()));
        fresh.setSummary(summaryJson(cnt == null ? 0 : cnt.intValue(), null, null, null,
                action + "；草稿已修改，请重新校验后发布"));
        planMapper.updateById(fresh);
    }

    @Transactional
    public int lock(LockRequest req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        boolean locked = req.getLocked() == null || req.getLocked();
        int count = 0;
        if (req.getIds() != null && !req.getIds().isEmpty()) {
            for (Long id : req.getIds()) {
                if (id == null) {
                    continue;
                }
                SchAssignment a = assignmentMapper.selectById(id);
                if (a == null) {
                    throw BizException.notFound("排班记录不存在：" + id);
                }
                SchPlan plan = requirePlan(a.getPlanId());
                checkDraft(plan);
                if (applyLock(a, locked)) {
                    count++;
                }
            }
            return count;
        }
        if (req.getPlanId() == null) {
            throw BizException.param("请指定要锁定/解锁的排班记录或版本");
        }
        SchPlan plan = requirePlan(req.getPlanId());
        checkDraft(plan);
        List<SchAssignment> list = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPlanId, req.getPlanId())
                .ge(req.getDateFrom() != null, SchAssignment::getWorkDate, req.getDateFrom())
                .le(req.getDateTo() != null, SchAssignment::getWorkDate, req.getDateTo())
                .eq(req.getPositionId() != null, SchAssignment::getPositionId, req.getPositionId())
                .eq(req.getPersonId() != null, SchAssignment::getPersonId, req.getPersonId()));
        for (SchAssignment a : list) {
            if (applyLock(a, locked)) {
                count++;
            }
        }
        return count;
    }

    private void checkDraft(SchPlan plan) {
        if (!"DRAFT".equals(plan.getStatus())) {
            throw BizException.conflict("只有草稿版本可以锁定/解锁，当前状态："
                    + SchConstants.label(SchConstants.PLAN_STATUS, plan.getStatus()));
        }
    }

    private boolean applyLock(SchAssignment a, boolean locked) {
        int target = locked ? 1 : 0;
        boolean changed = false;
        if (a.getLocked() == null || a.getLocked() != target) {
            a.setLocked(target);
            changed = true;
        }
        if (locked) {
            if (!"LOCKED".equals(a.getStatus())) {
                a.setStatus("LOCKED");
                changed = true;
            }
        } else if ("LOCKED".equals(a.getStatus())) {
            a.setStatus("NORMAL");
            changed = true;
        }
        if (!changed) {
            return false;
        }
        RowGuard.updated(assignmentMapper.updateById(a), "排班记录已被他人修改，请刷新后重试");
        return true;
    }

    // ---------------------------------------------------------------- 差异对比

    public SchVos.DiffVo diff(Long leftId, Long rightId) {
        SchPlan left = requirePlan(leftId);
        SchPlan right = requirePlan(rightId);
        Map<Long, String> personNames = new HashMap<>();
        for (SchPerson p : personMapper.selectList(null)) {
            personNames.put(p.getId(), p.getName());
        }
        Map<Long, String> posNames = new HashMap<>();
        for (SchPosition p : positionMapper.selectList(null)) {
            posNames.put(p.getId(), p.getName());
        }
        Map<Long, String> shiftNames = new HashMap<>();
        for (SchShiftTemplate s : shiftMapper.selectList(null)) {
            shiftNames.put(s.getId(), s.getName());
        }
        Map<String, SchAssignment> lm = new HashMap<>();
        for (SchAssignment a : assignmentsOf(leftId)) {
            lm.put(a.getWorkDate() + "|" + a.getPersonId(), a);
        }
        Map<String, SchAssignment> rm = new HashMap<>();
        for (SchAssignment a : assignmentsOf(rightId)) {
            rm.put(a.getWorkDate() + "|" + a.getPersonId(), a);
        }
        List<SchVos.DiffItemVo> items = new ArrayList<>();
        int added = 0;
        int removed = 0;
        int changed = 0;
        for (Map.Entry<String, SchAssignment> e : lm.entrySet()) {
            SchAssignment a = e.getValue();
            SchAssignment b = rm.get(e.getKey());
            if (b == null) {
                removed++;
                items.add(diffItem(a, null, "REMOVED", personNames, posNames, shiftNames));
            } else if (!Objects.equals(a.getShiftId(), b.getShiftId())
                    || !Objects.equals(a.getPositionId(), b.getPositionId())) {
                changed++;
                items.add(diffItem(a, b, "CHANGED", personNames, posNames, shiftNames));
            }
        }
        for (Map.Entry<String, SchAssignment> e : rm.entrySet()) {
            if (!lm.containsKey(e.getKey())) {
                added++;
                items.add(diffItem(null, e.getValue(), "ADDED", personNames, posNames, shiftNames));
            }
        }
        items.sort(Comparator.comparing(SchVos.DiffItemVo::getDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(x -> x.getPersonName() == null ? "" : x.getPersonName()));
        SchVos.DiffVo vo = new SchVos.DiffVo();
        vo.setLeftId(leftId);
        vo.setLeftLabel(versionLabel(left));
        vo.setRightId(rightId);
        vo.setRightLabel(versionLabel(right));
        vo.setAdded(added);
        vo.setRemoved(removed);
        vo.setChanged(changed);
        vo.setItems(items);
        vo.setSummary(added == 0 && removed == 0 && changed == 0
                ? "两个版本排班完全一致"
                : "新增 " + added + " 条，取消 " + removed + " 条，调整 " + changed + " 条");
        return vo;
    }

    private String versionLabel(SchPlan p) {
        return p.getName() + " v" + p.getVersionNo() + "（"
                + SchConstants.label(SchConstants.PLAN_STATUS, p.getStatus()) + "）";
    }

    private SchVos.DiffItemVo diffItem(SchAssignment a, SchAssignment b, String type,
                                       Map<Long, String> personNames, Map<Long, String> posNames,
                                       Map<Long, String> shiftNames) {
        SchAssignment ref = b != null ? b : a;
        SchVos.DiffItemVo it = new SchVos.DiffItemVo();
        it.setDate(ref.getWorkDate());
        it.setPersonId(ref.getPersonId());
        it.setPersonName(personNames.getOrDefault(ref.getPersonId(), "人员#" + ref.getPersonId()));
        it.setPositionId(ref.getPositionId());
        it.setPositionName(posNames.getOrDefault(ref.getPositionId(), "岗位#" + ref.getPositionId()));
        it.setType(type);
        it.setBefore(a == null ? "休" : cellText(a, shiftNames, posNames));
        it.setAfter(b == null ? "休" : cellText(b, shiftNames, posNames));
        return it;
    }

    private String cellText(SchAssignment a, Map<Long, String> shiftNames, Map<Long, String> posNames) {
        return posNames.getOrDefault(a.getPositionId(), "岗位#" + a.getPositionId()) + " / "
                + shiftNames.getOrDefault(a.getShiftId(), "班次#" + a.getShiftId())
                + (a.getStatus() != null && !"NORMAL".equals(a.getStatus()) && !"LOCKED".equals(a.getStatus())
                ? "（" + SchConstants.label(SchConstants.ASSIGN_STATUS, a.getStatus()) + "）" : "");
    }

    // ---------------------------------------------------------------- 导出

    public void export(Long planId, HttpServletResponse response) {
        SchPlan plan = requirePlan(planId);
        Map<Long, SchPerson> persons = loadPersonMap();
        Map<Long, SchPosition> positions = loadPositionMap();
        Map<Long, SchShiftTemplate> shifts = loadShiftMap();
        Map<Long, SchTeam> teams = new HashMap<>();
        Map<Long, Integer> teamSort = new HashMap<>();
        for (SchTeam t : teamMapper.selectList(null)) {
            teams.put(t.getId(), t);
            teamSort.put(t.getId(), t.getSortNo() == null ? 0 : t.getSortNo());
        }
        List<SchAssignment> list = assignmentsOf(planId);
        LocalDate[] range = planRange(plan);
        LocalDate from = LocalDate.of(range[0].getYear(), range[0].getMonthValue(), 1);
        LocalDate to = from.withDayOfMonth(from.lengthOfMonth());
        list.removeIf(a -> a.getWorkDate() == null || a.getWorkDate().isBefore(from) || a.getWorkDate().isAfter(to));
        list.sort(Comparator.comparing(SchAssignment::getWorkDate)
                .thenComparing(a -> {
                    SchPosition p = positions.get(a.getPositionId());
                    return p == null || p.getSortNo() == null ? 0 : p.getSortNo();
                })
                .thenComparing(a -> {
                    SchPerson p = persons.get(a.getPersonId());
                    return p == null || p.getSortNo() == null ? 0 : p.getSortNo();
                })
                .thenComparing(a -> shifts.get(a.getShiftId()) == null ? "" : String.valueOf(shifts.get(a.getShiftId()).getStartTime()))
                .thenComparing(a -> a.getId() == null ? 0L : a.getId()));
        List<String> headers = List.of("日期", "星期", "人员", "工号", "班组", "岗位", "班次", "开始时间", "结束时间",
                "时长(小时)", "状态", "来源", "锁定", "已确认", "备注");
        List<List<Object>> rows = new ArrayList<>();
        for (SchAssignment a : list) {
            SchPerson per = persons.get(a.getPersonId());
            SchPosition pos = positions.get(a.getPositionId());
            SchShiftTemplate sh = shifts.get(a.getShiftId());
            SchTeam team = per == null || per.getTeamId() == null ? null : teams.get(per.getTeamId());
            List<Object> row = new ArrayList<>();
            row.add(a.getWorkDate() == null ? "" : a.getWorkDate().toString());
            row.add(a.getWorkDate() == null ? "" : SchConstants.weekdayCn(a.getWorkDate().getDayOfWeek().getValue()));
            row.add(per == null ? "" : per.getName());
            row.add(per == null || per.getStaffNo() == null ? "" : per.getStaffNo());
            row.add(team == null ? "" : team.getName());
            row.add(pos == null ? "" : pos.getName());
            row.add(sh == null ? "" : sh.getName());
            row.add(a.getStartTime() == null && sh != null ? sh.getStartTime() : (a.getStartTime() == null ? "" : a.getStartTime()));
            row.add(a.getEndTime() == null && sh != null ? sh.getEndTime() : (a.getEndTime() == null ? "" : a.getEndTime()));
            row.add(sh == null ? "" : String.valueOf(ScheduleContextService.hoursOf(sh)));
            row.add(SchConstants.label(SchConstants.ASSIGN_STATUS, a.getStatus()));
            row.add(SchConstants.label(SchConstants.SOURCES, a.getSource()));
            row.add(a.getLocked() != null && a.getLocked() == 1 ? "是" : "否");
            row.add(a.getConfirmed() != null && a.getConfirmed() == 1 ? "是" : "否");
            row.add(a.getRemark() == null ? "" : a.getRemark());
            rows.add(row);
        }
        String sheet = "排班表";
        ExcelHelper.writeDynamic(response, plan.getName() + " v" + plan.getVersionNo(), sheet, headers, rows);
    }

    // ---------------------------------------------------------------- 供其它服务复用的工具

    /** 校验某人在某岗位某班次某天是否可行（供调班/变更模拟复用），返回硬/软违反项 */
    public List<ScheduleRuleChecker.Violation> checkAssignment(SchPlan plan, Long personId, Long positionId,
                                                               Long shiftId, LocalDate date,
                                                               Collection<SchAssignment> allAssignments,
                                                               Collection<Long> ignoreAssignmentIds) {
        LocalDate[] range = planRange(plan);
        SolveInput in = contextService.buildContext(range[0], range[1], null, null);
        ScheduleRuleChecker checker = new ScheduleRuleChecker(in);
        SolveInput.PersonIn pin = null;
        for (SolveInput.PersonIn p : in.getPersons()) {
            if (Objects.equals(p.getId(), personId)) {
                pin = p;
                break;
            }
        }
        SolveInput.PositionIn pos = null;
        for (SolveInput.PositionIn p : in.getPositions()) {
            if (Objects.equals(p.getId(), positionId)) {
                pos = p;
                break;
            }
        }
        SolveInput.ShiftIn sh = null;
        for (SolveInput.ShiftIn s : in.getShifts()) {
            if (Objects.equals(s.getId(), shiftId)) {
                sh = s;
                break;
            }
        }
        List<ScheduleRuleChecker.Violation> out = new ArrayList<>();
        if (pin == null) {
            out.add(ScheduleRuleChecker.Violation.hard("EMPLOYMENT", "人员状态", "人员不存在或未启用"));
            return out;
        }
        if (pos == null) {
            out.add(ScheduleRuleChecker.Violation.hard("POSITION", "岗位匹配", "岗位不存在"));
            return out;
        }
        if (sh == null) {
            out.add(ScheduleRuleChecker.Violation.hard("SHIFT", "班次", "班次不存在"));
            return out;
        }
        List<ScheduleRuleChecker.Occ> occs = new ArrayList<>();
        Set<Long> ignore = ignoreAssignmentIds == null ? Set.of() : new HashSet<>(ignoreAssignmentIds);
        for (SchAssignment a : allAssignments) {
            if (a.getPersonId() == null || !Objects.equals(a.getPersonId(), personId)) {
                continue;
            }
            if (a.getId() != null && ignore.contains(a.getId())) {
                continue;
            }
            SolveInput.ShiftIn osh = checker.shift(a.getShiftId());
            if (osh == null || a.getWorkDate() == null || a.getPositionId() == null) {
                continue;
            }
            occs.add(checker.occ(a.getWorkDate(), osh, a.getPositionId(), personId));
        }
        return checker.check(pin, pos, sh, date, occs);
    }
}

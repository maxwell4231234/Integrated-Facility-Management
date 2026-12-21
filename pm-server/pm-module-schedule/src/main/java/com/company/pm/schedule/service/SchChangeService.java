package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.UserContext;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ChangeSaveRequest;
import com.company.pm.schedule.dto.request.GenerateRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchChangeRequest;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPersonQual;
import com.company.pm.schedule.entity.SchPlan;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchChangeRequestMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPersonQualMapper;
import com.company.pm.schedule.mapper.SchPlanMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
 * 变更请求：影响分析（受影响排班/版本/覆盖缺口/建议）与重排生成新草稿版本。
 *
 * <p>典型场景：人员离职/借调/停用、资质过期、请假冲突、需求变更；也支持「新增人员」发起重排。
 */
@Service
public class SchChangeService {

    private final SchChangeRequestMapper mapper;
    private final SchPersonMapper personMapper;
    private final SchPositionMapper positionMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchPlanMapper planMapper;
    private final SchAssignmentMapper assignmentMapper;
    private final SchPersonQualMapper qualMapper;
    private final SchPlanService planService;
    private final SchCoverageService coverageService;
    private final SchNoticeService noticeService;
    private final com.company.pm.system.service.UserService userService;
    private final ObjectMapper objectMapper;

    public SchChangeService(SchChangeRequestMapper mapper, SchPersonMapper personMapper,
                            SchPositionMapper positionMapper, SchShiftTemplateMapper shiftMapper,
                            SchPlanMapper planMapper, SchAssignmentMapper assignmentMapper,
                            SchPersonQualMapper qualMapper, SchPlanService planService,
                            SchCoverageService coverageService, SchNoticeService noticeService,
                            com.company.pm.system.service.UserService userService, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.personMapper = personMapper;
        this.positionMapper = positionMapper;
        this.shiftMapper = shiftMapper;
        this.planMapper = planMapper;
        this.assignmentMapper = assignmentMapper;
        this.qualMapper = qualMapper;
        this.planService = planService;
        this.coverageService = coverageService;
        this.noticeService = noticeService;
        this.userService = userService;
        this.objectMapper = objectMapper;
    }

    public List<SchVos.ChangeVo> list(String status, String changeType) {
        List<SchChangeRequest> rows = mapper.selectList(new LambdaQueryWrapper<SchChangeRequest>()
                .eq(StringUtils.hasText(status), SchChangeRequest::getStatus, status)
                .eq(StringUtils.hasText(changeType), SchChangeRequest::getChangeType, changeType)
                .orderByDesc(SchChangeRequest::getId));
        List<SchVos.ChangeVo> out = new ArrayList<>();
        for (SchChangeRequest c : rows) {
            out.add(toVo(c));
        }
        return out;
    }

    public SchVos.ChangeVo detail(Long id) {
        return toVo(requireChange(id));
    }

    public SchChangeRequest requireChange(Long id) {
        SchChangeRequest c = id == null ? null : mapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("变更请求不存在或已删除");
        }
        return c;
    }

    // ---------------------------------------------------------------- 新建

    private String normalizeType(String raw) {
        String t = StringUtils.hasText(raw) ? raw.trim().toUpperCase() : "OTHER";
        if (!SchConstants.CHANGE_TYPES.containsKey(t)) {
            throw BizException.param("变更类型不合法：" + raw);
        }
        return t;
    }

    @Transactional
    public Long create(ChangeSaveRequest req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        String type = normalizeType(req.getChangeType());
        String targetType = StringUtils.hasText(req.getTargetType())
                ? req.getTargetType().trim().toUpperCase() : "PERSON";
        if (!"PERSON".equals(targetType) && !"POSITION".equals(targetType)) {
            throw BizException.param("变更对象类型只能是 PERSON 或 POSITION");
        }
        if (req.getTargetId() == null) {
            throw BizException.param("请选择变更对象");
        }
        String targetName;
        if ("PERSON".equals(targetType)) {
            SchPerson p = personMapper.selectById(req.getTargetId());
            if (p == null) {
                throw BizException.notFound("变更人员不存在");
            }
            targetName = p.getName();
        } else {
            SchPosition p = positionMapper.selectById(req.getTargetId());
            if (p == null) {
                throw BizException.notFound("变更岗位不存在");
            }
            targetName = p.getName();
        }
        LocalDate today = LocalDate.now();
        LocalDate from = req.getDateFrom() != null ? req.getDateFrom() : today;
        LocalDate to = req.getDateTo() != null ? req.getDateTo() : from.plusDays(30);
        if (to.isBefore(from)) {
            throw BizException.param("变更结束日期不能早于开始日期");
        }
        SchChangeRequest c = new SchChangeRequest();
        c.setChangeType(type);
        c.setTargetType(targetType);
        c.setTargetId(req.getTargetId());
        c.setDateFrom(from);
        c.setDateTo(to);
        String desc = StringUtils.hasText(req.getDescription()) ? req.getDescription().trim()
                : SchConstants.label(SchConstants.CHANGE_TYPES, type) + "：" + targetName;
        c.setDescription(desc);
        c.setRemark(StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
        c.setStatus("OPEN");
        mapper.insert(c);
        analyze(c.getId());
        return c.getId();
    }

    private Long findOpen(String type, Long targetId) {
        SchChangeRequest exist = mapper.selectOne(new LambdaQueryWrapper<SchChangeRequest>()
                .eq(SchChangeRequest::getChangeType, type)
                .eq(SchChangeRequest::getTargetType, "PERSON")
                .eq(SchChangeRequest::getTargetId, targetId)
                .in(SchChangeRequest::getStatus, List.of("OPEN", "ANALYZED"))
                .orderByDesc(SchChangeRequest::getId)
                .last("LIMIT 1"));
        return exist == null ? null : exist.getId();
    }

    /** 人员在职状态变更（离职/借调/停用）自动发起变更请求并分析影响；返回变更单 id（无变化返回 null） */
    @Transactional
    public Long onPersonStatusChanged(Long personId, String oldStatus, String newStatus) {
        if (personId == null || newStatus == null || Objects.equals(oldStatus, newStatus) || "ACTIVE".equals(newStatus)) {
            return null;
        }
        String type = switch (newStatus) {
            case "LEFT" -> "STAFF_LEFT";
            case "SECONDED" -> "STAFF_SECONDMENT";
            case "DISABLED" -> "STAFF_DISABLE";
            default -> "OTHER";
        };
        Long exist = findOpen(type, personId);
        if (exist != null) {
            return exist;
        }
        LocalDate[] autoRange = autoDateRange();
        ChangeSaveRequest req = new ChangeSaveRequest();
        req.setChangeType(type);
        req.setTargetType("PERSON");
        req.setTargetId(personId);
        req.setDateFrom(autoRange[0]);
        req.setDateTo(autoRange[1]);
        req.setDescription("人员状态变更：" + SchConstants.label(SchConstants.EMPLOYMENT_STATUS, oldStatus) + " → "
                + SchConstants.label(SchConstants.EMPLOYMENT_STATUS, newStatus) + "，自动发起重排评估");
        return create(req);
    }

    /**
     * 自动变更（人员状态变化 / 巡检）的默认影响区间：从今天起，至少覆盖所有生效版本的排班日期。
     * 不能固定 +60 天，否则跨月/远期已发布版本不会被纳入影响分析与重排范围。
     */
    private LocalDate[] autoDateRange() {
        LocalDate today = LocalDate.now();
        LocalDate to = today.plusDays(60);
        Set<Long> planIds = planService.activePlanIds();
        if (!planIds.isEmpty()) {
            for (SchPlan p : planMapper.selectBatchIds(planIds)) {
                LocalDate[] r = planRange(p);
                if (r[1] != null && r[1].isAfter(to)) {
                    to = r[1];
                }
            }
        }
        return new LocalDate[]{today, to};
    }

    /** 自动巡检：人员非在职/资质过期且有生效排班时生成变更请求 */
    @Transactional
    public List<SchVos.ChangeVo> detect() {
        List<SchVos.ChangeVo> created = new ArrayList<>();
        LocalDate today = LocalDate.now();
        Set<Long> activePlanIds = planService.activePlanIds();
        if (activePlanIds.isEmpty()) {
            return created;
        }
        List<SchAssignment> future = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .in(SchAssignment::getPlanId, activePlanIds)
                .ge(SchAssignment::getWorkDate, today));
        Set<Long> personIds = new HashSet<>();
        for (SchAssignment a : future) {
            if (a.getPersonId() != null) {
                personIds.add(a.getPersonId());
            }
        }
        for (Long pid : personIds) {
            SchPerson p = personMapper.selectById(pid);
            if (p == null) {
                continue;
            }
            String st = p.getEmploymentStatus();
            if (st != null && !"ACTIVE".equals(st)) {
                String type = switch (st) {
                    case "LEFT" -> "STAFF_LEFT";
                    case "SECONDED" -> "STAFF_SECONDMENT";
                    case "DISABLED" -> "STAFF_DISABLE";
                    default -> null;
                };
                if (type != null && findOpen(type, pid) == null) {
                    LocalDate[] autoRange = autoDateRange();
                    ChangeSaveRequest req = new ChangeSaveRequest();
                    req.setChangeType(type);
                    req.setTargetType("PERSON");
                    req.setTargetId(pid);
                    req.setDateFrom(autoRange[0]);
                    req.setDateTo(autoRange[1]);
                    req.setDescription("自动巡检：" + p.getName() + " 当前状态「"
                            + SchConstants.label(SchConstants.EMPLOYMENT_STATUS, st) + "」仍存在生效排班");
                    Long id = create(req);
                    created.add(detail(id));
                }
            }
            // 资质过期
            boolean qualExpiredImpact = false;
            for (SchPersonQual q : qualMapper.selectList(new LambdaQueryWrapper<SchPersonQual>()
                    .eq(SchPersonQual::getPersonId, pid))) {
                if (q.getValidTo() == null || "REVOKED".equals(q.getStatus()) || !q.getValidTo().isBefore(today)) {
                    continue;
                }
                for (SchAssignment a : future) {
                    if (!Objects.equals(a.getPersonId(), pid) || a.getWorkDate() == null
                            || !a.getWorkDate().isAfter(q.getValidTo())) {
                        continue;
                    }
                    SchPosition pos = a.getPositionId() == null ? null : positionMapper.selectById(a.getPositionId());
                    if (pos != null && pos.getRequireCert() != null && pos.getRequireCert() == 1
                            && Objects.equals(pos.getQualificationId(), q.getQualificationId())) {
                        qualExpiredImpact = true;
                        break;
                    }
                }
                if (qualExpiredImpact) {
                    break;
                }
            }
            if (qualExpiredImpact && findOpen("QUAL_EXPIRE", pid) == null) {
                LocalDate[] autoRange = autoDateRange();
                ChangeSaveRequest req = new ChangeSaveRequest();
                req.setChangeType("QUAL_EXPIRE");
                req.setTargetType("PERSON");
                req.setTargetId(pid);
                req.setDateFrom(autoRange[0]);
                req.setDateTo(autoRange[1]);
                req.setDescription("自动巡检：" + p.getName() + " 的岗位资质已过期，仍存在需持证岗位的排班");
                Long id = create(req);
                created.add(detail(id));
            }
        }
        return created;
    }

    // ---------------------------------------------------------------- 影响分析

    @Transactional
    public SchVos.ChangeVo analyze(Long id) {
        SchChangeRequest c = requireChange(id);
        if ("CLOSED".equals(c.getStatus())) {
            throw BizException.conflict("变更请求已关闭，无法重新分析");
        }
        SchVos.ChangeImpactVo impact = computeImpact(c);
        c.setImpactJson(writeJson(impact));
        if ("OPEN".equals(c.getStatus())) {
            c.setStatus("ANALYZED");
        }
        RowGuard.updated(mapper.updateById(c), "变更请求已被他人修改，请刷新后重试");
        return toVo(c);
    }

    private class AffectedRow {
        SchAssignment assignment;
        SchPlan plan;
    }

    private List<AffectedRow> affectedRows(SchChangeRequest c, LocalDate from, LocalDate to) {
        List<AffectedRow> out = new ArrayList<>();
        Set<Long> planIds = planService.activePlanIds();
        if (planIds.isEmpty()) {
            return out;
        }
        List<SchAssignment> candidates = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .in(SchAssignment::getPlanId, planIds)
                .between(SchAssignment::getWorkDate, from, to)
                .orderByAsc(SchAssignment::getWorkDate).orderByAsc(SchAssignment::getId));
        Map<Long, SchPlan> plans = new HashMap<>();
        for (SchPlan p : planMapper.selectBatchIds(planIds)) {
            plans.put(p.getId(), p);
        }
        boolean personTarget = "PERSON".equals(c.getTargetType());
        for (SchAssignment a : candidates) {
            if (personTarget) {
                if (!Objects.equals(a.getPersonId(), c.getTargetId())) {
                    continue;
                }
                if ("QUAL_EXPIRE".equals(c.getChangeType()) && !qualExpired(a)) {
                    continue;
                }
                if ("STAFF_ADD".equals(c.getChangeType())) {
                    continue;
                }
            } else if (!Objects.equals(a.getPositionId(), c.getTargetId())) {
                continue;
            }
            AffectedRow row = new AffectedRow();
            row.assignment = a;
            row.plan = plans.get(a.getPlanId());
            out.add(row);
        }
        return out;
    }

    private boolean qualExpired(SchAssignment a) {
        if (a.getPersonId() == null || a.getPositionId() == null || a.getWorkDate() == null) {
            return false;
        }
        SchPosition pos = positionMapper.selectById(a.getPositionId());
        if (pos == null || pos.getRequireCert() == null || pos.getRequireCert() != 1 || pos.getQualificationId() == null) {
            return false;
        }
        List<SchPersonQual> quals = qualMapper.selectList(new LambdaQueryWrapper<SchPersonQual>()
                .eq(SchPersonQual::getPersonId, a.getPersonId())
                .eq(SchPersonQual::getQualificationId, pos.getQualificationId()));
        boolean any = false;
        for (SchPersonQual q : quals) {
            if ("REVOKED".equals(q.getStatus())) {
                continue;
            }
            if (q.getValidTo() == null || !a.getWorkDate().isAfter(q.getValidTo())) {
                return false; // 仍有有效资质
            }
            any = true;
        }
        return any || quals.isEmpty();
    }

    private SchVos.ChangeImpactVo computeImpact(SchChangeRequest c) {
        SchVos.ChangeImpactVo vo = new SchVos.ChangeImpactVo();
        vo.setChangeRequestId(c.getId());
        vo.setChangeType(c.getChangeType());
        vo.setChangeTypeLabel(SchConstants.label(SchConstants.CHANGE_TYPES, c.getChangeType()));
        LocalDate from = c.getDateFrom() != null ? c.getDateFrom() : LocalDate.now();
        LocalDate to = c.getDateTo() != null ? c.getDateTo() : from.plusDays(30);
        vo.setDateFrom(from);
        vo.setDateTo(to);
        String targetName = null;
        if ("PERSON".equals(c.getTargetType())) {
            SchPerson p = c.getTargetId() == null ? null : personMapper.selectById(c.getTargetId());
            targetName = p == null ? null : p.getName();
        } else {
            SchPosition p = c.getTargetId() == null ? null : positionMapper.selectById(c.getTargetId());
            targetName = p == null ? null : p.getName();
        }
        vo.setTargetName(targetName);
        List<AffectedRow> affectedRows = affectedRows(c, from, to);

        Map<Long, String> posNames = new HashMap<>();
        for (SchPosition p : positionMapper.selectList(null)) {
            posNames.put(p.getId(), p.getName());
        }
        Map<Long, String> shiftNames = new HashMap<>();
        for (SchShiftTemplate s : shiftMapper.selectList(null)) {
            shiftNames.put(s.getId(), s.getName());
        }
        Map<Long, String> personNames = new HashMap<>();
        for (SchPerson p : personMapper.selectList(null)) {
            personNames.put(p.getId(), p.getName());
        }
        Set<Long> affectedPlanIds = new LinkedHashSet<>();
        Map<String, Object> affectedItem = null;
        for (AffectedRow row : affectedRows) {
            SchAssignment a = row.assignment;
            affectedPlanIds.add(a.getPlanId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("assignmentId", a.getId());
            item.put("planId", a.getPlanId());
            item.put("planName", row.plan == null ? null : row.plan.getName());
            item.put("planStatus", row.plan == null ? null : row.plan.getStatus());
            item.put("date", a.getWorkDate() == null ? null : a.getWorkDate().toString());
            item.put("personId", a.getPersonId());
            item.put("personName", personNames.get(a.getPersonId()));
            item.put("positionId", a.getPositionId());
            item.put("positionName", posNames.get(a.getPositionId()));
            item.put("shiftId", a.getShiftId());
            item.put("shiftName", shiftNames.get(a.getShiftId()));
            vo.getAffected().add(item);
        }
        vo.setAffectedAssignments(affectedRows.size());
        vo.setAffectedPlans(affectedPlanIds.size());

        // ---- 覆盖缺口：移除受影响排班后仍低于最少人数的位置 ----
        Map<Long, SchPlan> planById = new HashMap<>();
        for (Long pid : affectedPlanIds) {
            SchPlan p = planMapper.selectById(pid);
            if (p != null) {
                planById.put(pid, p);
            }
        }
        Set<Long> removedIds = new HashSet<>();
        Map<Long, List<SchAssignment>> remainingByPlan = new HashMap<>();
        for (AffectedRow row : affectedRows) {
            removedIds.add(row.assignment.getId());
        }
        for (SchPlan p : planById.values()) {
            List<SchAssignment> remain = new ArrayList<>();
            for (SchAssignment a : planService.assignmentsOf(p.getId())) {
                if (!removedIds.contains(a.getId())) {
                    remain.add(a);
                }
            }
            remainingByPlan.put(p.getId(), remain);
        }
        Set<String> gapSeen = new LinkedHashSet<>();
        for (AffectedRow row : affectedRows) {
            SchPlan plan = row.plan;
            if (plan == null) {
                continue;
            }
            LocalDate[] range = planRange(plan);
            String gapKey0 = plan.getId() + "|" + row.assignment.getWorkDate() + "|"
                    + row.assignment.getPositionId() + "|" + row.assignment.getShiftId();
            if (!gapSeen.add(gapKey0)) {
                continue;
            }
            Map<String, Integer> gotMap = new HashMap<>();
            for (SchAssignment a : remainingByPlan.getOrDefault(plan.getId(), List.of())) {
                if (a.getWorkDate() == null || a.getPositionId() == null || a.getShiftId() == null) {
                    continue;
                }
                if (a.getWorkDate().isBefore(from) || a.getWorkDate().isAfter(to)) {
                    continue;
                }
                gotMap.merge(a.getWorkDate() + "|" + a.getPositionId() + "|" + a.getShiftId(), 1, Integer::sum);
            }
            for (SchCoverageService.Expanded ex : coverageService.expand(from, to, List.of(row.assignment.getPositionId()))) {
                String key = ex.getDate() + "|" + ex.getPositionId() + "|" + ex.getShiftId();
                if (!key.equals(row.assignment.getWorkDate() + "|" + row.assignment.getPositionId() + "|"
                        + row.assignment.getShiftId())) {
                    continue;
                }
                int got = gotMap.getOrDefault(key, 0);
                if (got < ex.getMinCount()) {
                    Map<String, Object> gap = new LinkedHashMap<>();
                    gap.put("planId", plan.getId());
                    gap.put("planName", plan.getName());
                    gap.put("date", ex.getDate().toString());
                    gap.put("positionId", ex.getPositionId());
                    gap.put("positionName", posNames.get(ex.getPositionId()));
                    gap.put("shiftId", ex.getShiftId());
                    gap.put("shiftName", shiftNames.get(ex.getShiftId()));
                    gap.put("required", ex.getMinCount());
                    gap.put("got", got);
                    gap.put("missing", ex.getMinCount() - got);
                    vo.getGaps().add(gap);
                }
            }
        }
        vo.setGapCount(vo.getGaps().size());

        // ---- 建议 ----
        if (affectedRows.isEmpty()) {
            if ("STAFF_ADD".equals(c.getChangeType())) {
                vo.getSuggestions().add("新增人员已就绪，所选日期范围内没有需要腾挪的排班");
                vo.getSuggestions().add("如希望立即安排班次，可执行重排生成新草稿版本，或手工调整并发布");
            } else {
                vo.getSuggestions().add("当前生效/草稿版本在所选日期范围内没有受影响的排班，无需重排");
            }
        } else {
            vo.getSuggestions().add("受影响排班 " + affectedRows.size() + " 条，涉及 " + affectedPlanIds.size() + " 个排班版本");
            vo.getSuggestions().add(vo.getGaps().isEmpty()
                    ? "移除受影响班次后暂无覆盖缺口（仍建议重排确认其他硬约束）"
                    : "移除受影响班次后预计产生 " + vo.getGaps().size() + " 个覆盖缺口，需由其他可用人员补位");
            vo.getSuggestions().add("执行重排：复制最新版本为新草稿并局部重排，不修改已发布快照");
        }
        vo.setSummary(affectedRows.isEmpty()
                ? "影响分析：" + (vo.getSuggestions().isEmpty() ? "无受影响排班" : vo.getSuggestions().get(0))
                : "影响分析：受影响排班 " + affectedRows.size() + " 条，涉及 " + affectedPlanIds.size()
                + " 个版本，预计缺口 " + vo.getGapCount() + " 个");
        return vo;
    }

    // ---------------------------------------------------------------- 重排

    @Transactional
    public SchVos.SolveResponse reschedule(Long id, GenerateRequest req) {
        SchChangeRequest c = requireChange(id);
        if ("CLOSED".equals(c.getStatus())) {
            throw BizException.conflict("变更请求已关闭，无法重排");
        }
        LocalDate from = c.getDateFrom() != null ? c.getDateFrom() : LocalDate.now();
        LocalDate to = c.getDateTo() != null ? c.getDateTo() : from.plusDays(30);
        SchVos.ChangeImpactVo impact = computeImpact(c);
        c.setImpactJson(writeJson(impact));

        // 受影响月份（按受影响排班所属版本）
        Map<Long, SchPlan> planById = new HashMap<>();
        Set<Long> affectedPlanIds = new LinkedHashSet<>();
        for (Map<String, Object> item : impact.getAffected()) {
            Object pid = item.get("planId");
            if (pid instanceof Number) {
                affectedPlanIds.add(((Number) pid).longValue());
            }
        }
        for (Long pid : affectedPlanIds) {
            SchPlan p = planMapper.selectById(pid);
            if (p != null && p.getYear() != null && p.getMonth() != null) {
                planById.put(pid, p);
            }
        }
        // 月份 → 该月受影响岗位
        Map<String, int[]> months = new LinkedHashMap<>();
        Map<String, Set<Long>> monthPositions = new HashMap<>();
        for (Map<String, Object> item : impact.getAffected()) {
            Object pidObj = item.get("planId");
            Object posObj = item.get("positionId");
            if (!(pidObj instanceof Number)) {
                continue;
            }
            SchPlan p = planById.get(((Number) pidObj).longValue());
            if (p == null) {
                continue;
            }
            String key = p.getYear() + "-" + p.getMonth();
            months.putIfAbsent(key, new int[]{p.getYear(), p.getMonth()});
            if (posObj instanceof Number) {
                monthPositions.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(((Number) posObj).longValue());
            }
        }
        if (months.isEmpty()) {
            int y = req != null && req.getYear() != null ? req.getYear() : from.getYear();
            int m = req != null && req.getMonth() != null ? req.getMonth() : from.getMonthValue();
            months.put(y + "-" + m, new int[]{y, m});
        }
        List<int[]> sorted = new ArrayList<>(months.values());
        sorted.sort(Comparator.comparingInt((int[] a) -> a[0]).thenComparingInt(a -> a[1]));

        SchVos.SolveResponse first = null;
        SchPlan firstDraft = null;
        List<String> allExplanations = new ArrayList<>();
        for (int[] ym : sorted) {
            int y = ym[0];
            int m = ym[1];
            LocalDate mStart = LocalDate.of(y, m, 1);
            LocalDate mEnd = mStart.withDayOfMonth(mStart.lengthOfMonth());
            SchPlan source = planService.latestPlan(y, m, null);
            GenerateRequest g = new GenerateRequest();
            g.setMode("PARTIAL");
            g.setStrategy(req != null && StringUtils.hasText(req.getStrategy()) ? req.getStrategy() : "BALANCE");
            g.setWeightFairness(req == null ? null : req.getWeightFairness());
            g.setWeightPreference(req == null ? null : req.getWeightPreference());
            g.setWeightContinuity(req == null ? null : req.getWeightContinuity());
            g.setWeightOvertime(req == null ? null : req.getWeightOvertime());
            g.setWeightNightRest(req == null ? null : req.getWeightNightRest());
            g.setTimeLimitSeconds(req == null ? null : req.getTimeLimitSeconds());
            g.setSeed(req == null ? null : req.getSeed());
            g.setRemark("变更单 #" + id + " 自动重排");
            LocalDate sf = from.isBefore(mStart) ? mStart : from;
            LocalDate st = to.isAfter(mEnd) ? mEnd : to;
            if (st.isBefore(sf)) {
                sf = mStart;
                st = mEnd;
            }
            if (req != null && req.getScopeFrom() != null && req.getScopeFrom().isAfter(sf)) {
                sf = req.getScopeFrom();
            }
            if (req != null && req.getScopeTo() != null && req.getScopeTo().isBefore(st)) {
                st = req.getScopeTo();
            }
            if (st.isBefore(sf)) {
                sf = mStart;
                st = mEnd;
            }
            g.setScopeFrom(sf);
            g.setScopeTo(st);
            Set<Long> posIds = new LinkedHashSet<>(monthPositions.getOrDefault(y + "-" + m, Set.of()));
            if (req != null && req.getPositionIds() != null && !req.getPositionIds().isEmpty()) {
                posIds.addAll(req.getPositionIds());
            }
            if (!posIds.isEmpty()) {
                g.setPositionIds(new ArrayList<>(posIds));
            }
            SchPlan draft;
            int lockedConfirmed = 0;
            if (source == null) {
                g.setYear(y);
                g.setMonth(m);
                g.setMode("FULL");
            } else {
                draft = planService.cloneAsNewDraft(source, "RESCHEDULE", "变更单 #" + id + " 重排生成草稿");
                // 默认锁定已发布且已确认、且不在受影响清单里的班次（PRD 4.7 第 4 步）
                Set<String> affectedKeys = new HashSet<>();
                for (Map<String, Object> item : impact.getAffected()) {
                    Object d = item.get("date");
                    Object p = item.get("personId");
                    if (d != null && p != null) {
                        affectedKeys.add(d + "|" + p);
                    }
                }
                lockedConfirmed = planService.lockConfirmedFromSource(source.getId(), draft.getId(), affectedKeys);
                g.setPlanId(draft.getId());
                if (firstDraft == null) {
                    firstDraft = draft;
                }
            }
            SchVos.SolveResponse resp = planService.generate(g);
            if (first == null) {
                first = resp;
                if (firstDraft != null) {
                    first.setPlanId(firstDraft.getId());
                    first.setVersionNo(firstDraft.getVersionNo());
                    first.setPlanStatus(firstDraft.getStatus());
                }
            }
            allExplanations.add(y + "年" + m + "月：缺口 " + resp.getUnfilledCount() + " 项，软得分 "
                    + (resp.getSoftScore() == null ? 0 : resp.getSoftScore())
                    + (lockedConfirmed > 0 ? "，已默认锁定已确认班次 " + lockedConfirmed + " 条" : ""));
        }
        if (first == null) {
            throw BizException.param("未生成任何排班版本");
        }
        c.setStatus("RESOLVED");
        c.setResultPlanId(first.getPlanId());
        c.setHandledBy(UserContext.userId());
        c.setHandledAt(LocalDateTime.now());
        if (req != null && StringUtils.hasText(req.getRemark())) {
            c.setRemark(req.getRemark().trim());
        }
        c.setDescription(c.getDescription());
        RowGuard.updated(mapper.updateById(c), "变更请求已被他人修改，请刷新后重试");
        // 通知受影响人员（去重）
        Set<Long> notifyPersons = new LinkedHashSet<>();
        for (Map<String, Object> item : impact.getAffected()) {
            Object p = item.get("personId");
            if (p instanceof Number) {
                notifyPersons.add(((Number) p).longValue());
            }
        }
        Set<Long> notifyPlans = new LinkedHashSet<>();
        if (first.getPlanId() != null) {
            notifyPlans.add(first.getPlanId());
        }
        for (Long personId : notifyPersons) {
            try {
                noticeService.sendToPerson(personId, "CHANGE", "排班变更重排已生成草稿",
                        "变更单 #" + id + "（" + SchConstants.label(SchConstants.CHANGE_TYPES, c.getChangeType())
                                + "）已生成新的排班草稿版本，发布后生效，请留意后续通知。", "CHANGE", id);
            } catch (Exception ignored) {
                // 通知失败不影响重排
            }
        }
        first.getExplanations().addAll(allExplanations);
        return first;
    }

    @Transactional
    public SchVos.ChangeVo close(Long id) {
        SchChangeRequest c = requireChange(id);
        if ("CLOSED".equals(c.getStatus())) {
            return toVo(c);
        }
        c.setStatus("CLOSED");
        RowGuard.updated(mapper.updateById(c), "变更请求已被他人修改，请刷新后重试");
        return toVo(c);
    }

    @Transactional
    public void delete(Long id) {
        requireChange(id);
        mapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 工具

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return null;
        }
    }

    private LocalDate[] planRange(SchPlan plan) {
        if (plan.getDateFrom() != null && plan.getDateTo() != null) {
            return new LocalDate[]{plan.getDateFrom(), plan.getDateTo()};
        }
        int y = plan.getYear() == null ? LocalDate.now().getYear() : plan.getYear();
        int m = plan.getMonth() == null ? LocalDate.now().getMonthValue() : plan.getMonth();
        LocalDate from = LocalDate.of(y, m, 1);
        return new LocalDate[]{from, from.withDayOfMonth(from.lengthOfMonth())};
    }

    private SchVos.ChangeVo toVo(SchChangeRequest c) {
        SchVos.ChangeVo vo = new SchVos.ChangeVo();
        vo.setId(c.getId());
        vo.setChangeType(c.getChangeType());
        vo.setChangeTypeLabel(SchConstants.label(SchConstants.CHANGE_TYPES, c.getChangeType()));
        vo.setTargetType(c.getTargetType());
        vo.setTargetId(c.getTargetId());
        if ("PERSON".equals(c.getTargetType())) {
            SchPerson p = c.getTargetId() == null ? null : personMapper.selectById(c.getTargetId());
            vo.setTargetName(p == null ? null : p.getName());
        } else {
            SchPosition p = c.getTargetId() == null ? null : positionMapper.selectById(c.getTargetId());
            vo.setTargetName(p == null ? null : p.getName());
        }
        vo.setDateFrom(c.getDateFrom());
        vo.setDateTo(c.getDateTo());
        vo.setDescription(c.getDescription());
        vo.setStatus(c.getStatus());
        vo.setStatusLabel(SchConstants.label(SchConstants.CHANGE_STATUS, c.getStatus()));
        vo.setImpactJson(c.getImpactJson());
        if (StringUtils.hasText(c.getImpactJson())) {
            try {
                vo.setImpact(objectMapper.readValue(c.getImpactJson(), SchVos.ChangeImpactVo.class));
            } catch (Exception ignored) {
                // 旧/损坏 JSON 忽略
            }
        }
        vo.setResultPlanId(c.getResultPlanId());
        vo.setHandledBy(c.getHandledBy());
        if (c.getHandledBy() != null) {
            vo.setHandledByName(userService.nameMap(List.of(c.getHandledBy())).get(c.getHandledBy()));
        }
        vo.setHandledAt(c.getHandledAt());
        vo.setRemark(c.getRemark());
        vo.setCreatedAt(c.getCreatedAt());
        return vo;
    }
}

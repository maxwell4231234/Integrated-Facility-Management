package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.UserContext;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ApprovalRequest;
import com.company.pm.schedule.dto.request.SwapCreateRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.engine.ScheduleRuleChecker;
import com.company.pm.schedule.engine.SolveInput;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPlan;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.entity.SchSwapRequest;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPlanMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import com.company.pm.schedule.mapper.SchSwapRequestMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 调班 / 替班 / 单向调整：申请前校验（资质、岗位覆盖、休息、工时、锁定、请假）、
 * 审批通过后复制生成新的草稿版本并落地调整，不直接改已发布快照。
 */
@Service
public class SchSwapService {

    private final SchSwapRequestMapper mapper;
    private final SchAssignmentMapper assignmentMapper;
    private final SchPlanMapper planMapper;
    private final SchPersonMapper personMapper;
    private final SchPositionMapper positionMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchPlanService planService;
    private final ScheduleContextService contextService;
    private final SchCoverageService coverageService;
    private final SchNoticeService noticeService;
    private final com.company.pm.system.service.UserService userService;
    private final ObjectMapper objectMapper;

    public SchSwapService(SchSwapRequestMapper mapper, SchAssignmentMapper assignmentMapper,
                          SchPlanMapper planMapper, SchPersonMapper personMapper,
                          SchPositionMapper positionMapper, SchShiftTemplateMapper shiftMapper,
                          SchPlanService planService, ScheduleContextService contextService,
                          SchCoverageService coverageService, SchNoticeService noticeService,
                          com.company.pm.system.service.UserService userService, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.assignmentMapper = assignmentMapper;
        this.planMapper = planMapper;
        this.personMapper = personMapper;
        this.positionMapper = positionMapper;
        this.shiftMapper = shiftMapper;
        this.planService = planService;
        this.contextService = contextService;
        this.coverageService = coverageService;
        this.noticeService = noticeService;
        this.userService = userService;
        this.objectMapper = objectMapper;
    }

    public List<SchVos.SwapVo> list(Long personId, String status, Long planId) {
        List<SchSwapRequest> rows = mapper.selectList(new LambdaQueryWrapper<SchSwapRequest>()
                .eq(StringUtils.hasText(status), SchSwapRequest::getStatus, status)
                .eq(planId != null, SchSwapRequest::getPlanId, planId)
                .and(personId != null, w -> w.eq(SchSwapRequest::getRequesterPersonId, personId)
                        .or().eq(SchSwapRequest::getTargetPersonId, personId))
                .orderByDesc(SchSwapRequest::getId));
        List<SchVos.SwapVo> out = new ArrayList<>();
        for (SchSwapRequest r : rows) {
            out.add(toVo(r));
        }
        return out;
    }

    public SchVos.SwapVo detail(Long id) {
        return toVo(requireSwap(id));
    }

    public SchSwapRequest requireSwap(Long id) {
        SchSwapRequest r = id == null ? null : mapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("调班申请不存在或已删除");
        }
        return r;
    }

    // ---------------------------------------------------------------- 校验

    private static class Eval {
        SchVos.SwapVo vo;
        SchAssignment origin;
        SchAssignment target;
        SchPlan plan;
        String type;
        String requesterName;
        String targetName;
    }

    private String normalizeType(String raw) {
        String t = StringUtils.hasText(raw) ? raw.trim().toUpperCase() : "SWAP";
        if (!SchConstants.SWAP_TYPES.containsKey(t)) {
            throw BizException.param("调班类型只能是 SWAP / COVER / ADJUST");
        }
        return t;
    }

    public SchVos.SwapVo preview(SwapCreateRequest req) {
        return evaluate(req).vo;
    }

    private Eval evaluate(SwapCreateRequest req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        String type = normalizeType(req.getSwapType());
        Eval e = new Eval();
        e.type = type;
        e.vo = new SchVos.SwapVo();
        e.vo.setSwapType(type);
        e.vo.setSwapTypeLabel(SchConstants.label(SchConstants.SWAP_TYPES, type));
        e.vo.setReason(req.getReason());

        // ---- 原排班定位 ----
        SchAssignment origin = null;
        if (req.getOriginAssignmentId() != null) {
            origin = assignmentMapper.selectById(req.getOriginAssignmentId());
        } else if (req.getRequesterPersonId() != null && req.getOriginDate() != null && req.getOriginShiftId() != null) {
            Set<Long> active = planService.activePlanIds();
            if (!active.isEmpty()) {
                List<SchAssignment> cand = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                        .eq(SchAssignment::getPersonId, req.getRequesterPersonId())
                        .eq(SchAssignment::getWorkDate, req.getOriginDate())
                        .eq(SchAssignment::getShiftId, req.getOriginShiftId())
                        .in(SchAssignment::getPlanId, active)
                        .orderByDesc(SchAssignment::getId));
                if (!cand.isEmpty()) {
                    origin = cand.get(0);
                }
            }
        }
        if (origin == null) {
            return failResult(e, req, null, "ORIGIN_EXISTS", "原排班", "未找到申请人的原排班记录，请确认排班已生成/发布");
        }
        if (req.getRequesterPersonId() == null) {
            req.setRequesterPersonId(origin.getPersonId());
        }
        if (!Objects.equals(origin.getPersonId(), req.getRequesterPersonId())) {
            return failResult(e, req, origin, "ORIGIN_OWNER", "原排班归属", "原排班不属于申请人");
        }
        SchPlan plan = planMapper.selectById(origin.getPlanId());
        if (plan == null) {
            return failResult(e, req, origin, "PLAN_EXISTS", "排班版本", "原排班所属版本不存在或已删除");
        }
        e.origin = origin;
        e.plan = plan;
        e.vo.setRequesterPersonId(req.getRequesterPersonId());
        e.vo.setOriginAssignmentId(origin.getId());
        e.vo.setOriginDate(origin.getWorkDate());
        e.vo.setOriginShiftId(origin.getShiftId());
        e.vo.setOriginPositionName(positionName(origin.getPositionId()));
        e.vo.setOriginShiftName(shiftName(origin.getShiftId()));
        e.vo.setOriginShiftId(origin.getShiftId());
        e.vo.setPlanId(plan.getId());

        // ---- 目标信息 ----
        boolean needTargetPerson = "SWAP".equals(type) || "COVER".equals(type);
        SchPerson targetPerson = null;
        boolean targetPersonOk = true;
        String targetPersonMsg = "校验通过";
        if (needTargetPerson) {
            if (req.getTargetPersonId() == null) {
                targetPersonOk = false;
                targetPersonMsg = "请选择目标人员";
            } else if (Objects.equals(req.getTargetPersonId(), req.getRequesterPersonId())) {
                targetPersonOk = false;
                targetPersonMsg = "目标人员不能是申请人本人";
            } else {
                targetPerson = personMapper.selectById(req.getTargetPersonId());
                if (targetPerson == null) {
                    targetPersonOk = false;
                    targetPersonMsg = "目标人员不存在";
                } else if (!"ACTIVE".equals(targetPerson.getEmploymentStatus())
                        || (targetPerson.getActive() != null && targetPerson.getActive() != 1)) {
                    targetPersonOk = false;
                    targetPersonMsg = "目标人员不在职/已停用：" + targetPerson.getName() + "（"
                            + SchConstants.label(SchConstants.EMPLOYMENT_STATUS, targetPerson.getEmploymentStatus()) + "）";
                }
            }
        }
        if (!targetPersonOk) {
            return failResult(e, req, origin, "TARGET_PERSON", "目标人员", targetPersonMsg);
        }
        e.targetName = targetPerson == null ? null : targetPerson.getName();
        e.vo.setTargetPersonId(req.getTargetPersonId());
        e.vo.setTargetPersonName(e.targetName);

        SchAssignment target = null;
        SchShiftTemplate targetShift = null;
        if ("SWAP".equals(type)) {
            if (req.getTargetDate() == null) {
                return failResult(e, req, origin, "TARGET_ASSIGN", "目标班次", "请提供目标班次的日期");
            }
            List<SchAssignment> cand = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                    .eq(SchAssignment::getPlanId, origin.getPlanId())
                    .eq(SchAssignment::getPersonId, req.getTargetPersonId())
                    .eq(SchAssignment::getWorkDate, req.getTargetDate())
                    .eq(req.getTargetShiftId() != null, SchAssignment::getShiftId, req.getTargetShiftId())
                    .orderByAsc(SchAssignment::getId));
            if (cand.isEmpty()) {
                return failResult(e, req, origin, "TARGET_ASSIGN", "目标班次",
                        "目标人员在该版本中没有" + req.getTargetDate() + " 的对应排班记录");
            }
            target = cand.get(0);
            e.target = target;
            e.vo.setTargetDate(target.getWorkDate());
            e.vo.setTargetShiftId(target.getShiftId());
            e.vo.setTargetShiftName(shiftName(target.getShiftId()));
        } else if ("ADJUST".equals(type)) {
            if (req.getTargetShiftId() == null) {
                return failResult(e, req, origin, "TARGET_SHIFT", "目标班次", "请选择调整后的班次");
            }
            targetShift = shiftMapper.selectById(req.getTargetShiftId());
            if (targetShift == null || (targetShift.getActive() != null && targetShift.getActive() != 1)) {
                return failResult(e, req, origin, "TARGET_SHIFT", "目标班次", "目标班次不存在或已停用");
            }
            e.vo.setTargetDate(origin.getWorkDate());
            e.vo.setTargetShiftId(targetShift.getId());
            e.vo.setTargetShiftName(targetShift.getName());
        } else {
            e.vo.setTargetDate(req.getTargetDate());
        }
        e.vo.setRequesterName(personName(req.getRequesterPersonId()));

        // ---- 锁定 ----
        boolean originLocked = origin.getLocked() != null && origin.getLocked() == 1;
        boolean targetLocked = target != null && target.getLocked() != null && target.getLocked() == 1;
        if (originLocked || targetLocked) {
            return failResult(e, req, origin, "LOCKED", "锁定冲突",
                    originLocked ? "原排班已锁定，不可调班/替班" : "目标班次已锁定，不可互换");
        }

        // ---- 模拟调整后的排班 ----
        List<SchAssignment> all = planService.assignmentsOf(plan.getId());
        List<SchAssignment> sim = new ArrayList<>();
        Map<Long, SchAssignment> simById = new HashMap<>();
        for (SchAssignment a : all) {
            SchAssignment copy = cloneAssignment(a);
            sim.add(copy);
            simById.put(copy.getId(), copy);
        }
        SchAssignment simOrigin = simById.get(origin.getId());
        if (simOrigin == null) {
            return failResult(e, req, origin, "ORIGIN_EXISTS", "原排班", "原排班记录已不存在");
        }
        List<SchAssignment> changed = new ArrayList<>();
        if ("SWAP".equals(type)) {
            SchAssignment simTarget = simById.get(e.target.getId());
            if (simTarget == null) {
                return failResult(e, req, origin, "TARGET_ASSIGN", "目标班次", "目标排班记录已不存在");
            }
            simOrigin.setPersonId(req.getTargetPersonId());
            markSwapRow(simOrigin);
            simTarget.setPersonId(req.getRequesterPersonId());
            markSwapRow(simTarget);
            changed.add(simOrigin);
            changed.add(simTarget);
        } else if ("COVER".equals(type)) {
            simOrigin.setPersonId(req.getTargetPersonId());
            markSwapRow(simOrigin);
            changed.add(simOrigin);
        } else {
            simOrigin.setShiftId(targetShift.getId());
            simOrigin.setStartTime(targetShift.getStartTime());
            simOrigin.setEndTime(targetShift.getEndTime());
            markSwapRow(simOrigin);
            changed.add(simOrigin);
        }

        // ---- 用同一份规则检查器校验被调整的行 ----
        LocalDate[] range = planRange(plan);
        SolveInput in = contextService.buildContext(range[0], range[1], null, null);
        ScheduleRuleChecker checker = new ScheduleRuleChecker(in);
        Map<Long, SolveInput.PersonIn> personMap = new HashMap<>();
        for (SolveInput.PersonIn p : in.getPersons()) {
            personMap.put(p.getId(), p);
        }
        Map<Long, SolveInput.PositionIn> posMap = new HashMap<>();
        for (SolveInput.PositionIn p : in.getPositions()) {
            posMap.put(p.getId(), p);
        }
        Map<String, List<String>> categoryMsgs = new LinkedHashMap<>();
        for (String code : List.of("PERSON_ACTIVE", "POSITION_MATCH", "QUALIFICATION", "NIGHT_LIMIT",
                "LEAVE_CONFLICT", "TIME_OVERLAP", "REST_RULES", "COVERAGE")) {
            categoryMsgs.put(code, new ArrayList<>());
        }
        for (SchAssignment row : changed) {
            SolveInput.PersonIn pin = personMap.get(row.getPersonId());
            SolveInput.PositionIn pos = posMap.get(row.getPositionId());
            SolveInput.ShiftIn sh = checker.shift(row.getShiftId());
            if (pin == null || pos == null || sh == null) {
                categoryMsgs.get("PERSON_ACTIVE").add("人员/岗位/班次不存在或未启用（"
                        + personName(row.getPersonId()) + " " + row.getWorkDate() + "）");
                continue;
            }
            List<ScheduleRuleChecker.Occ> occs = new ArrayList<>();
            for (SchAssignment other : sim) {
                if (!Objects.equals(other.getPersonId(), row.getPersonId())
                        || Objects.equals(other.getId(), row.getId())) {
                    continue;
                }
                SolveInput.ShiftIn osh = checker.shift(other.getShiftId());
                if (osh == null || other.getWorkDate() == null || other.getPositionId() == null) {
                    continue;
                }
                occs.add(checker.occ(other.getWorkDate(), osh, other.getPositionId(), row.getPersonId()));
            }
            List<ScheduleRuleChecker.Violation> vs = checker.check(pin, pos, sh, row.getWorkDate(), occs);
            for (ScheduleRuleChecker.Violation v : ScheduleRuleChecker.hardOnly(vs)) {
                String category = categoryOf(v.getCode());
                String msg = personName(row.getPersonId()) + " " + row.getWorkDate() + " " + sh.getName()
                        + "：" + v.getMessage();
                List<String> list = categoryMsgs.get(category);
                if (list != null && !list.contains(msg)) {
                    list.add(msg);
                }
            }
        }
        // ---- 覆盖人数仍满足 ----
        List<SchCoverageService.Expanded> expanded = coverageService.expand(range[0], range[1], null);
        Map<String, SchCoverageService.Expanded> reqMap = new HashMap<>();
        for (SchCoverageService.Expanded ex : expanded) {
            reqMap.put(ex.getDate() + "|" + ex.getPositionId() + "|" + ex.getShiftId(), ex);
        }
        Map<String, Integer> gotMap = new HashMap<>();
        for (SchAssignment a : sim) {
            if (a.getWorkDate() == null || a.getPositionId() == null || a.getShiftId() == null) {
                continue;
            }
            gotMap.merge(a.getWorkDate() + "|" + a.getPositionId() + "|" + a.getShiftId(), 1, Integer::sum);
        }
        Set<String> checkKeys = new LinkedHashSet<>();
        for (SchAssignment row : changed) {
            checkKeys.add(row.getWorkDate() + "|" + row.getPositionId() + "|" + row.getShiftId());
        }
        if ("ADJUST".equals(type)) {
            checkKeys.add(origin.getWorkDate() + "|" + origin.getPositionId() + "|" + origin.getShiftId());
        }
        for (String key : checkKeys) {
            SchCoverageService.Expanded ex = reqMap.get(key);
            if (ex == null) {
                continue;
            }
            int got = gotMap.getOrDefault(key, 0);
            if (got < ex.getMinCount()) {
                String msg = ex.getDate() + " " + positionName(ex.getPositionId()) + " / " + shiftName(ex.getShiftId())
                        + " 需 " + ex.getMinCount() + " 人，调整后仅 " + got + " 人";
                List<String> list = categoryMsgs.get("COVERAGE");
                if (!list.contains(msg)) {
                    list.add(msg);
                }
            }
        }
        // ---- 组装校验清单 ----
        List<SchVos.ValidationCheck> checks = new ArrayList<>();
        checks.add(new SchVos.ValidationCheck("ORIGIN", "原排班有效", true, true,
                origin.getWorkDate() + " " + personName(origin.getPersonId()) + " / "
                        + positionName(origin.getPositionId()) + " / " + shiftName(origin.getShiftId())));
        checks.add(new SchVos.ValidationCheck("LOCKED", "锁定冲突", true, true, "原排班及目标班次均未锁定"));
        if (needTargetPerson) {
            checks.add(new SchVos.ValidationCheck("TARGET_PERSON", "目标人员", true, true,
                    e.targetName + " 在职可用"));
        }
        if ("SWAP".equals(type)) {
            checks.add(new SchVos.ValidationCheck("TARGET_ASSIGN", "目标班次", true, true,
                    e.target.getWorkDate() + " " + shiftName(e.target.getShiftId()) + " / "
                            + positionName(e.target.getPositionId())));
        } else if ("ADJUST".equals(type)) {
            checks.add(new SchVos.ValidationCheck("TARGET_SHIFT", "目标班次有效", true, true,
                    targetShift.getName() + "（" + targetShift.getStartTime() + "-" + targetShift.getEndTime() + "）"));
        }
        String[][] meta = {
                {"PERSON_ACTIVE", "人员在岗状态"},
                {"POSITION_MATCH", "岗位匹配 / 兼岗限制"},
                {"QUALIFICATION", "资质有效性"},
                {"NIGHT_LIMIT", "夜班限制"},
                {"LEAVE_CONFLICT", "请假冲突"},
                {"TIME_OVERLAP", "时间重叠"},
                {"REST_RULES", "休息间隔与周工时等规则"},
                {"COVERAGE", "覆盖人数满足"}
        };
        for (String[] m : meta) {
            List<String> msgs = categoryMsgs.getOrDefault(m[0], List.of());
            boolean pass = msgs.isEmpty();
            checks.add(new SchVos.ValidationCheck(m[0], m[1], pass, true,
                    pass ? "校验通过" : String.join("；", msgs)));
        }
        e.vo.setChecks(checks);
        e.vo.setValid(checks.stream().allMatch(c -> Boolean.TRUE.equals(c.getPass())));
        e.vo.setValidationJson(writeChecks(checks));
        return e;
    }

    private String categoryOf(String violationCode) {
        if ("EMPLOYMENT".equals(violationCode)) {
            return "PERSON_ACTIVE";
        }
        if ("POSITION".equals(violationCode)) {
            return "POSITION_MATCH";
        }
        if ("QUALIFICATION".equals(violationCode)) {
            return "QUALIFICATION";
        }
        if ("NIGHT_FORBIDDEN".equals(violationCode)) {
            return "NIGHT_LIMIT";
        }
        if ("LEAVE".equals(violationCode)) {
            return "LEAVE_CONFLICT";
        }
        if ("OVERLAP".equals(violationCode)) {
            return "TIME_OVERLAP";
        }
        return "REST_RULES";
    }

    private Eval failResult(Eval e, SwapCreateRequest req, SchAssignment origin, String code, String label, String msg) {
        if (e.vo == null) {
            e.vo = new SchVos.SwapVo();
        }
        e.vo.setValid(false);
        List<SchVos.ValidationCheck> checks = new ArrayList<>();
        checks.add(new SchVos.ValidationCheck(code, label, false, true, msg));
        e.vo.setChecks(checks);
        e.vo.setValidationJson(writeChecks(checks));
        if (origin != null) {
            e.vo.setOriginAssignmentId(origin.getId());
            e.vo.setOriginDate(origin.getWorkDate());
            e.vo.setOriginShiftId(origin.getShiftId());
            e.vo.setOriginShiftName(shiftName(origin.getShiftId()));
            e.vo.setOriginPositionName(positionName(origin.getPositionId()));
            e.vo.setRequesterPersonId(origin.getPersonId());
            e.vo.setRequesterName(personName(origin.getPersonId()));
            e.vo.setPlanId(origin.getPlanId());
        }
        if (req != null) {
            e.vo.setTargetPersonId(req.getTargetPersonId());
            e.vo.setTargetPersonName(personName(req.getTargetPersonId()));
            e.vo.setTargetDate(req.getTargetDate());
            if (req.getTargetShiftId() != null) {
                e.vo.setTargetShiftId(req.getTargetShiftId());
                e.vo.setTargetShiftName(shiftName(req.getTargetShiftId()));
            }
            e.vo.setReason(req.getReason());
        }
        return e;
    }

    private SchAssignment cloneAssignment(SchAssignment a) {
        SchAssignment c = new SchAssignment();
        c.setId(a.getId());
        c.setPlanId(a.getPlanId());
        c.setWorkDate(a.getWorkDate());
        c.setPositionId(a.getPositionId());
        c.setShiftId(a.getShiftId());
        c.setPersonId(a.getPersonId());
        c.setStartTime(a.getStartTime());
        c.setEndTime(a.getEndTime());
        c.setStatus(a.getStatus());
        c.setSource(a.getSource());
        c.setLocked(a.getLocked());
        c.setConfirmed(a.getConfirmed());
        c.setConfirmedAt(a.getConfirmedAt());
        c.setRemark(a.getRemark());
        return c;
    }

    private void markSwapRow(SchAssignment a) {
        a.setStatus("SWAP");
        a.setSource("SWAP");
        a.setLocked(0);
        a.setConfirmed(0);
        a.setConfirmedAt(null);
    }

    private String writeChecks(List<SchVos.ValidationCheck> checks) {
        try {
            return objectMapper.writeValueAsString(checks);
        } catch (Exception e) {
            return "[]";
        }
    }

    private List<SchVos.ValidationCheck> parseChecks(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<SchVos.ValidationCheck>>() {
            });
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    // ---------------------------------------------------------------- 申请

    @Transactional
    public Long create(SwapCreateRequest req) {
        Eval e = evaluate(req);
        if (!Boolean.TRUE.equals(e.vo.getValid())) {
            throw BizException.param("调班校验未通过：" + failedSummary(e.vo));
        }
        SchSwapRequest r = new SchSwapRequest();
        r.setSwapType(e.type);
        r.setRequesterPersonId(req.getRequesterPersonId());
        r.setOriginAssignmentId(e.origin.getId());
        r.setOriginDate(e.origin.getWorkDate());
        r.setOriginShiftId(e.origin.getShiftId());
        r.setOriginPositionId(e.origin.getPositionId());
        if ("ADJUST".equals(e.type)) {
            r.setTargetPersonId(null);
            r.setTargetDate(e.origin.getWorkDate());
            r.setTargetShiftId(req.getTargetShiftId());
        } else if ("SWAP".equals(e.type)) {
            r.setTargetPersonId(req.getTargetPersonId());
            r.setTargetDate(e.target.getWorkDate());
            r.setTargetShiftId(e.target.getShiftId());
        } else {
            r.setTargetPersonId(req.getTargetPersonId());
            r.setTargetDate(null);
            r.setTargetShiftId(null);
        }
        r.setReason(StringUtils.hasText(req.getReason()) ? req.getReason().trim() : null);
        r.setStatus("PENDING");
        r.setValidationJson(e.vo.getValidationJson());
        r.setPlanId(e.plan.getId());
        mapper.insert(r);
        return r.getId();
    }

    private String failedSummary(SchVos.SwapVo vo) {
        StringBuilder sb = new StringBuilder();
        if (vo.getChecks() != null) {
            for (SchVos.ValidationCheck c : vo.getChecks()) {
                if (!Boolean.TRUE.equals(c.getPass())) {
                    if (sb.length() > 0) {
                        sb.append("；");
                    }
                    sb.append(c.getLabel()).append("：").append(c.getMessage());
                }
            }
        }
        return sb.length() == 0 ? "校验未通过" : sb.toString();
    }

    // ---------------------------------------------------------------- 审批

    @Transactional
    public SchVos.SwapVo approve(Long id, ApprovalRequest req) {
        SchSwapRequest sw = requireSwap(id);
        if (!"PENDING".equals(sw.getStatus())) {
            throw BizException.conflict("只有待审批的调班申请可以审批，当前状态："
                    + SchConstants.label(SchConstants.SWAP_STATUS, sw.getStatus()));
        }
        boolean approved = req != null && Boolean.TRUE.equals(req.getApproved());
        if (!approved) {
            sw.setStatus("REJECTED");
            sw.setApproverId(UserContext.userId());
            sw.setApprovedAt(LocalDateTime.now());
            sw.setApproveRemark(req != null && StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
            RowGuard.updated(mapper.updateById(sw), "调班申请已被他人修改，请刷新后重试");
            safeNotice(sw.getRequesterPersonId(), "换班申请未通过",
                    "您的" + SchConstants.label(SchConstants.SWAP_TYPES, sw.getSwapType()) + "申请（"
                            + sw.getOriginDate() + "）未通过"
                            + (StringUtils.hasText(sw.getApproveRemark()) ? "，原因：" + sw.getApproveRemark() : "") + "。",
                    sw.getId());
            return toVo(sw);
        }
        SwapCreateRequest cr = new SwapCreateRequest();
        cr.setSwapType(sw.getSwapType());
        cr.setRequesterPersonId(sw.getRequesterPersonId());
        cr.setOriginAssignmentId(sw.getOriginAssignmentId());
        cr.setOriginDate(sw.getOriginDate());
        cr.setOriginShiftId(sw.getOriginShiftId());
        cr.setTargetPersonId(sw.getTargetPersonId());
        cr.setTargetDate(sw.getTargetDate());
        cr.setTargetShiftId(sw.getTargetShiftId());
        cr.setReason(sw.getReason());
        Eval e = evaluate(cr);
        if (!Boolean.TRUE.equals(e.vo.getValid())) {
            throw BizException.conflict("当前排班已变化，调班校验未通过：" + failedSummary(e.vo));
        }
        SchPlan source = e.plan;
        String typeLabel = SchConstants.label(SchConstants.SWAP_TYPES, e.type);
        SchPlan draft = planService.cloneAsNewDraft(source, "SWAP",
                "调班申请 #" + sw.getId() + "（" + typeLabel + "）生成");
        SchAssignment originRow = findRow(draft.getId(), e.origin);
        if (originRow == null) {
            throw BizException.conflict("生成新版本失败：未找到原排班记录");
        }
        if ("SWAP".equals(e.type)) {
            SchAssignment targetRow = findRow(draft.getId(), e.target);
            if (targetRow == null) {
                throw BizException.conflict("生成新版本失败：未找到目标排班记录");
            }
            originRow.setPersonId(sw.getTargetPersonId());
            targetRow.setPersonId(sw.getRequesterPersonId());
            markSwapRow(originRow);
            markSwapRow(targetRow);
            RowGuard.updated(assignmentMapper.updateById(originRow), "排班记录已被他人修改，请刷新后重试");
            RowGuard.updated(assignmentMapper.updateById(targetRow), "排班记录已被他人修改，请刷新后重试");
        } else if ("COVER".equals(e.type)) {
            originRow.setPersonId(sw.getTargetPersonId());
            markSwapRow(originRow);
            RowGuard.updated(assignmentMapper.updateById(originRow), "排班记录已被他人修改，请刷新后重试");
        } else {
            SchShiftTemplate ts = shiftMapper.selectById(sw.getTargetShiftId());
            if (ts == null) {
                throw BizException.conflict("目标班次已不存在");
            }
            originRow.setShiftId(ts.getId());
            originRow.setStartTime(ts.getStartTime());
            originRow.setEndTime(ts.getEndTime());
            markSwapRow(originRow);
            RowGuard.updated(assignmentMapper.updateById(originRow), "排班记录已被他人修改，请刷新后重试");
        }
        sw.setStatus("APPROVED");
        sw.setApproverId(UserContext.userId());
        sw.setApprovedAt(LocalDateTime.now());
        sw.setApproveRemark(req != null && StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
        sw.setValidationJson(e.vo.getValidationJson());
        sw.setResultPlanId(draft.getId());
        RowGuard.updated(mapper.updateById(sw), "调班申请已被他人修改，请刷新后重试");

        String content = "您的" + typeLabel + "申请（" + e.vo.getOriginDate() + " "
                + e.vo.getOriginShiftName() + "）已通过，已生成新草稿版本（v" + draft.getVersionNo()
                + "），发布后生效。";
        safeNotice(sw.getRequesterPersonId(), "调班申请已通过", content, sw.getId());
        if (sw.getTargetPersonId() != null && !Objects.equals(sw.getTargetPersonId(), sw.getRequesterPersonId())) {
            String targetContent = "您有新的" + typeLabel + "安排：" + e.vo.getOriginDate() + " "
                    + e.vo.getOriginShiftName() + "（" + e.vo.getOriginPositionName() + "）"
                    + ("SWAP".equals(e.type) ? "，与" + e.vo.getRequesterName() + "互换班次" : "，替班")
                    + "，已生成新草稿版本（v" + draft.getVersionNo() + "），发布后生效。";
            safeNotice(sw.getTargetPersonId(), "排班调整通知", targetContent, sw.getId());
        }
        return toVo(sw);
    }

    private SchAssignment findRow(Long planId, SchAssignment src) {
        List<SchAssignment> rows = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPlanId, planId)
                .eq(SchAssignment::getPersonId, src.getPersonId())
                .eq(SchAssignment::getWorkDate, src.getWorkDate())
                .eq(SchAssignment::getShiftId, src.getShiftId())
                .eq(SchAssignment::getPositionId, src.getPositionId())
                .orderByAsc(SchAssignment::getId));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void safeNotice(Long personId, String title, String content, Long refId) {
        try {
            noticeService.sendToPerson(personId, "SWAP", title, content, "SWAP", refId);
        } catch (Exception ignored) {
            // 通知失败不影响审批
        }
    }

    @Transactional
    public void cancel(Long id) {
        SchSwapRequest sw = requireSwap(id);
        if (!"PENDING".equals(sw.getStatus())) {
            throw BizException.conflict("只有待审批的调班申请可以取消，当前状态："
                    + SchConstants.label(SchConstants.SWAP_STATUS, sw.getStatus()));
        }
        sw.setStatus("CANCELLED");
        RowGuard.updated(mapper.updateById(sw), "调班申请已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        requireSwap(id);
        mapper.deleteById(id);
    }

    public void checkOwner(SchSwapRequest sw, Long personId) {
        if (!Objects.equals(sw.getRequesterPersonId(), personId)) {
            throw BizException.forbidden("无权操作他人的调班申请");
        }
    }

    // ---------------------------------------------------------------- 视图

    private SchVos.SwapVo toVo(SchSwapRequest r) {
        SchVos.SwapVo vo = new SchVos.SwapVo();
        vo.setId(r.getId());
        vo.setSwapType(r.getSwapType());
        vo.setSwapTypeLabel(SchConstants.label(SchConstants.SWAP_TYPES, r.getSwapType()));
        vo.setRequesterPersonId(r.getRequesterPersonId());
        vo.setRequesterName(personName(r.getRequesterPersonId()));
        vo.setOriginAssignmentId(r.getOriginAssignmentId());
        vo.setOriginDate(r.getOriginDate());
        vo.setOriginShiftId(r.getOriginShiftId());
        vo.setOriginShiftName(shiftName(r.getOriginShiftId()));
        vo.setOriginPositionName(positionName(r.getOriginPositionId()));
        vo.setTargetPersonId(r.getTargetPersonId());
        vo.setTargetPersonName(personName(r.getTargetPersonId()));
        vo.setTargetDate(r.getTargetDate());
        vo.setTargetShiftId(r.getTargetShiftId());
        vo.setTargetShiftName(shiftName(r.getTargetShiftId()));
        vo.setReason(r.getReason());
        vo.setStatus(r.getStatus());
        vo.setStatusLabel(SchConstants.label(SchConstants.SWAP_STATUS, r.getStatus()));
        vo.setValidationJson(r.getValidationJson());
        List<SchVos.ValidationCheck> checks = parseChecks(r.getValidationJson());
        vo.setChecks(checks);
        vo.setValid(!checks.isEmpty() && checks.stream().allMatch(c -> Boolean.TRUE.equals(c.getPass())));
        vo.setApproverId(r.getApproverId());
        vo.setApproverName(r.getApproverId() == null ? null : userService.nameMap(List.of(r.getApproverId())).get(r.getApproverId()));
        vo.setApprovedAt(r.getApprovedAt());
        vo.setApproveRemark(r.getApproveRemark());
        vo.setPlanId(r.getPlanId());
        vo.setResultPlanId(r.getResultPlanId());
        vo.setCreatedAt(r.getCreatedAt());
        return vo;
    }

    private String personName(Long id) {
        if (id == null) {
            return null;
        }
        SchPerson p = personMapper.selectById(id);
        return p == null ? null : p.getName();
    }

    private String shiftName(Long id) {
        if (id == null) {
            return null;
        }
        SchShiftTemplate s = shiftMapper.selectById(id);
        return s == null ? null : s.getName();
    }

    private String positionName(Long id) {
        if (id == null) {
            return null;
        }
        SchPosition p = positionMapper.selectById(id);
        return p == null ? null : p.getName();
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
}

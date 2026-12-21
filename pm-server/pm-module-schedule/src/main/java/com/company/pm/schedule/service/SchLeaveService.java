package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.UserContext;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ApprovalRequest;
import com.company.pm.schedule.dto.request.LeaveSaveRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchChangeRequest;
import com.company.pm.schedule.entity.SchLeaveRequest;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPlan;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchChangeRequestMapper;
import com.company.pm.schedule.mapper.SchLeaveRequestMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPlanMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchTeam;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 请假申请与审批。
 *
 * <p>关键口径（PRD 5.3）：批准请假**不静默覆盖或删除已发布排班**，
 * 而是把冲突班次标记为 {@code LEAVE_CONFLICT} 并生成一条待重排的变更请求（LEAVE_CHANGE），
 * 由管理员做影响分析后生成新草稿版本重排。
 */
@Service
public class SchLeaveService {

    private final SchLeaveRequestMapper mapper;
    private final SchPersonMapper personMapper;
    private final SchPlanMapper planMapper;
    private final SchAssignmentMapper assignmentMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchTeamMapper teamMapper;
    private final SchPositionMapper positionMapper;
    private final SchChangeRequestMapper changeMapper;
    private final SchPlanService planService;
    private final ScheduleContextService contextService;
    private final SchNoticeService noticeService;
    private final com.company.pm.system.service.UserService userService;
    private final ObjectMapper objectMapper;
    private final SchChangeService changeService;

    public SchLeaveService(SchLeaveRequestMapper mapper, SchPersonMapper personMapper, SchPlanMapper planMapper,
                           SchAssignmentMapper assignmentMapper, SchShiftTemplateMapper shiftMapper,
                           SchTeamMapper teamMapper, SchPositionMapper positionMapper,
                           SchChangeRequestMapper changeMapper, SchPlanService planService,
                           ScheduleContextService contextService, SchNoticeService noticeService,
                           com.company.pm.system.service.UserService userService, ObjectMapper objectMapper,
                           SchChangeService changeService) {
        this.mapper = mapper;
        this.personMapper = personMapper;
        this.planMapper = planMapper;
        this.assignmentMapper = assignmentMapper;
        this.shiftMapper = shiftMapper;
        this.teamMapper = teamMapper;
        this.positionMapper = positionMapper;
        this.changeMapper = changeMapper;
        this.planService = planService;
        this.contextService = contextService;
        this.noticeService = noticeService;
        this.userService = userService;
        this.objectMapper = objectMapper;
        this.changeService = changeService;
    }

    public List<SchVos.LeaveVo> list(Long personId, String status, Long teamId, String keyword) {
        List<SchLeaveRequest> rows = mapper.selectList(new LambdaQueryWrapper<SchLeaveRequest>()
                .eq(personId != null, SchLeaveRequest::getPersonId, personId)
                .eq(StringUtils.hasText(status), SchLeaveRequest::getStatus, status)
                .orderByDesc(SchLeaveRequest::getId));
        Map<Long, SchPerson> persons = loadPersonMap();
        Set<Long> activePlanIds = planService.activePlanIds();
        Map<Long, SchShiftTemplate> shifts = loadShiftMap();
        List<SchVos.LeaveVo> out = new ArrayList<>();
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        for (SchLeaveRequest lv : rows) {
            SchPerson p = persons.get(lv.getPersonId());
            if (teamId != null && (p == null || !Objects.equals(teamId, p.getTeamId()))) {
                continue;
            }
            if (kw != null && (p == null || p.getName() == null || !p.getName().contains(kw))) {
                continue;
            }
            out.add(toVo(lv, persons, activePlanIds, shifts));
        }
        return out;
    }

    public SchVos.LeaveVo detail(Long id) {
        return toVo(requireLeave(id), loadPersonMap(), planService.activePlanIds(), loadShiftMap());
    }

    public SchLeaveRequest requireLeave(Long id) {
        SchLeaveRequest lv = id == null ? null : mapper.selectById(id);
        if (lv == null) {
            throw BizException.notFound("请假记录不存在或已删除");
        }
        return lv;
    }

    @Transactional
    public Long create(LeaveSaveRequest req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        if (req.getPersonId() == null) {
            throw BizException.param("请选择请假人员");
        }
        SchPerson person = personMapper.selectById(req.getPersonId());
        if (person == null) {
            throw BizException.notFound("请假人员不存在");
        }
        String leaveType = StringUtils.hasText(req.getLeaveType())
                ? req.getLeaveType().trim().toUpperCase() : "PERSONAL";
        if (!SchConstants.LEAVE_TYPES.containsKey(leaveType)) {
            throw BizException.param("请假类型不合法：" + req.getLeaveType());
        }
        if (req.getStartDate() == null || req.getEndDate() == null) {
            throw BizException.param("请假开始日期和结束日期不能为空");
        }
        if (req.getEndDate().isBefore(req.getStartDate())) {
            throw BizException.param("请假结束日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(req.getStartDate(), req.getEndDate()) > 366) {
            throw BizException.param("单次请假不能超过 366 天");
        }
        String startTime = normalizeTime(req.getStartTime(), "请假开始时间");
        String endTime = normalizeTime(req.getEndTime(), "请假结束时间");
        if ((startTime == null) != (endTime == null)) {
            throw BizException.param("请假开始时间与结束时间需同时填写或同时留空");
        }
        if (startTime != null) {
            int a = SchConstants.parseMinutes(startTime);
            int b = SchConstants.parseMinutes(endTime);
            if (a == b) {
                throw BizException.param("请假开始时间与结束时间不能相同");
            }
        }
        // 与同人待审批/已批准请假重叠校验
        for (SchLeaveRequest exist : mapper.selectList(new LambdaQueryWrapper<SchLeaveRequest>()
                .eq(SchLeaveRequest::getPersonId, req.getPersonId())
                .in(SchLeaveRequest::getStatus, List.of("PENDING", "APPROVED"))
                .le(SchLeaveRequest::getStartDate, req.getEndDate())
                .ge(SchLeaveRequest::getEndDate, req.getStartDate()))) {
            throw BizException.conflict("与已有请假记录时间重叠：" + exist.getStartDate() + " ~ " + exist.getEndDate()
                    + "（" + SchConstants.label(SchConstants.LEAVE_STATUS, exist.getStatus()) + "）");
        }
        SchLeaveRequest lv = new SchLeaveRequest();
        lv.setPersonId(req.getPersonId());
        lv.setLeaveType(leaveType);
        lv.setStartDate(req.getStartDate());
        lv.setEndDate(req.getEndDate());
        lv.setStartTime(startTime);
        lv.setEndTime(endTime);
        lv.setReason(StringUtils.hasText(req.getReason()) ? req.getReason().trim() : null);
        lv.setAttachment(StringUtils.hasText(req.getAttachment()) ? req.getAttachment().trim() : null);
        lv.setStatus("PENDING");
        mapper.insert(lv);
        return lv.getId();
    }

    private String normalizeTime(String raw, String label) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        int m = SchConstants.parseMinutes(raw);
        if (m < 0) {
            throw BizException.param(label + "格式应为 HH:mm，例如 08:00");
        }
        return SchConstants.formatMinutes(m);
    }

    @Transactional
    public SchVos.LeaveVo approve(Long id, ApprovalRequest req) {
        SchLeaveRequest lv = requireLeave(id);
        if (!"PENDING".equals(lv.getStatus())) {
            throw BizException.conflict("只有待审批的请假可以审批，当前状态："
                    + SchConstants.label(SchConstants.LEAVE_STATUS, lv.getStatus()));
        }
        boolean approved = req != null && Boolean.TRUE.equals(req.getApproved());
        lv.setStatus(approved ? "APPROVED" : "REJECTED");
        lv.setApproverId(UserContext.userId());
        lv.setApprovedAt(LocalDateTime.now());
        lv.setApproveRemark(req != null && StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
        RowGuard.updated(mapper.updateById(lv), "请假记录已被他人修改，请刷新后重试");

        Map<Long, SchPerson> persons = loadPersonMap();
        SchPerson person = persons.get(lv.getPersonId());
        String personName = person == null ? "人员#" + lv.getPersonId() : person.getName();
        String typeLabel = SchConstants.label(SchConstants.LEAVE_TYPES, lv.getLeaveType());
        Set<Long> activePlanIds = planService.activePlanIds();
        Map<Long, SchShiftTemplate> shifts = loadShiftMap();
        List<Conflict> conflicts = conflictsOf(lv, activePlanIds, shifts);

        if (approved) {
            // 冲突班次只打标记，不删除/不改派（不静默覆盖已发布排班）
            Set<Long> touchedPlans = new HashSet<>();
            for (Conflict c : conflicts) {
                SchAssignment a = c.assignment;
                touchedPlans.add(a.getPlanId());
                if (!"LEAVE_CONFLICT".equals(a.getStatus())) {
                    a.setStatus("LEAVE_CONFLICT");
                    assignmentMapper.updateById(a);
                }
            }
            for (Long planId : touchedPlans) {
                planService.markStale(planId, "请假批准导致排班冲突（请假单 #" + lv.getId() + "）");
            }
            if (!conflicts.isEmpty()) {
                SchChangeRequest cr = new SchChangeRequest();
                cr.setChangeType("LEAVE_CHANGE");
                cr.setTargetType("PERSON");
                cr.setTargetId(lv.getPersonId());
                cr.setDateFrom(lv.getStartDate());
                cr.setDateTo(lv.getEndDate());
                cr.setDescription("请假批准（" + personName + " / " + typeLabel + " " + lv.getStartDate() + " ~ "
                        + lv.getEndDate() + "）产生 " + conflicts.size() + " 条排班冲突，待重排");
                cr.setStatus("OPEN");
                cr.setImpactJson(leaveImpactJson(lv, personName, typeLabel, conflicts, shifts, touchedPlans));
                changeMapper.insert(cr);
                // 统一用变更影响分析引擎重算（补齐受影响版本/岗位/班次/覆盖缺口/建议，与手工变更单口径一致）
                try {
                    changeService.analyze(cr.getId());
                } catch (Exception ignored) {
                    // 分析失败保留上面的基础影响信息，不影响请假审批
                }
            }
            String content = personName + " 的" + typeLabel + "申请（" + lv.getStartDate() + " ~ " + lv.getEndDate()
                    + "）已批准" + (conflicts.isEmpty() ? "，当前排班无冲突。"
                    : "，共 " + conflicts.size() + " 条排班受影响，已生成待重排变更，将生成新草稿版本处理。");
            safeNotice(lv.getPersonId(), "LEAVE", "请假申请已批准", content, "LEAVE", lv.getId());
        } else {
            String content = "您的" + typeLabel + "申请（" + lv.getStartDate() + " ~ " + lv.getEndDate() + "）未通过"
                    + (StringUtils.hasText(lv.getApproveRemark()) ? "，原因：" + lv.getApproveRemark() : "")
                    + "。";
            safeNotice(lv.getPersonId(), "LEAVE", "请假申请未通过", content, "LEAVE", lv.getId());
        }
        return toVo(lv, persons, activePlanIds, shifts);
    }

    private void safeNotice(Long personId, String kind, String title, String content, String refType, Long refId) {
        try {
            noticeService.sendToPerson(personId, kind, title, content, refType, refId);
        } catch (Exception ignored) {
            // 通知失败不影响审批结果
        }
    }

    private String leaveImpactJson(SchLeaveRequest lv, String personName, String typeLabel,
                                   List<Conflict> conflicts, Map<Long, SchShiftTemplate> shifts, Set<Long> planIds) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("changeRequestId", null);
        m.put("changeType", "LEAVE_CHANGE");
        m.put("changeTypeLabel", SchConstants.label(SchConstants.CHANGE_TYPES, "LEAVE_CHANGE"));
        m.put("targetName", personName);
        m.put("dateFrom", lv.getStartDate() == null ? null : lv.getStartDate().toString());
        m.put("dateTo", lv.getEndDate() == null ? null : lv.getEndDate().toString());
        m.put("affectedAssignments", conflicts.size());
        m.put("affectedPlans", planIds.size());
        List<Map<String, Object>> affected = new ArrayList<>();
        for (Conflict c : conflicts) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("assignmentId", c.assignment.getId());
            item.put("planId", c.assignment.getPlanId());
            item.put("date", c.assignment.getWorkDate() == null ? null : c.assignment.getWorkDate().toString());
            item.put("personId", c.assignment.getPersonId());
            item.put("positionId", c.assignment.getPositionId());
            item.put("shiftId", c.assignment.getShiftId());
            item.put("shiftName", c.shift == null ? null : c.shift.getName());
            affected.add(item);
        }
        m.put("affected", affected);
        m.put("gaps", new ArrayList<>());
        m.put("gapCount", 0);
        m.put("suggestions", List.of(
                "已批准请假人员不可排班，冲突班次已标记为「请假冲突」",
                "建议对该人员受影响日期执行变更重排，生成新的草稿版本后再发布"));
        m.put("summary", "请假批准产生 " + conflicts.size() + " 条排班冲突，涉及 " + planIds.size() + " 个版本，待重排");
        try {
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return null;
        }
    }

    @Transactional
    public void cancel(Long id) {
        SchLeaveRequest lv = requireLeave(id);
        if (!"PENDING".equals(lv.getStatus())) {
            throw BizException.conflict("只有待审批的请假可以取消，当前状态："
                    + SchConstants.label(SchConstants.LEAVE_STATUS, lv.getStatus()));
        }
        lv.setStatus("CANCELLED");
        RowGuard.updated(mapper.updateById(lv), "请假记录已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        SchLeaveRequest lv = requireLeave(id);
        mapper.deleteById(id);
        if ("APPROVED".equals(lv.getStatus()) && lv.getPersonId() != null
                && lv.getStartDate() != null && lv.getEndDate() != null) {
            // 清理冲突标记（若该班次仍存在）
            for (SchAssignment a : assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                    .eq(SchAssignment::getPersonId, lv.getPersonId())
                    .eq(SchAssignment::getStatus, "LEAVE_CONFLICT")
                    .ge(SchAssignment::getWorkDate, lv.getStartDate().minusDays(1))
                    .le(SchAssignment::getWorkDate, lv.getEndDate()))) {
                a.setStatus("NORMAL");
                assignmentMapper.updateById(a);
            }
        }
    }

    // ---------------------------------------------------------------- 冲突计算

    private Map<Long, SchPerson> loadPersonMap() {
        Map<Long, SchPerson> map = new HashMap<>();
        for (SchPerson p : personMapper.selectList(null)) {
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

    private static class Conflict {
        private SchAssignment assignment;
        private SchPlan plan;
        private SchShiftTemplate shift;
    }

    private List<Conflict> conflictsOf(SchLeaveRequest lv, Set<Long> activePlanIds,
                                       Map<Long, SchShiftTemplate> shifts) {
        List<Conflict> out = new ArrayList<>();
        if (lv.getPersonId() == null || lv.getStartDate() == null || lv.getEndDate() == null
                || activePlanIds == null || activePlanIds.isEmpty()) {
            return out;
        }
        List<SchAssignment> rows = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPersonId, lv.getPersonId())
                .in(SchAssignment::getPlanId, activePlanIds)
                .ge(SchAssignment::getWorkDate, lv.getStartDate().minusDays(1))
                .le(SchAssignment::getWorkDate, lv.getEndDate()));
        if (rows.isEmpty()) {
            return out;
        }
        Map<Long, SchPlan> plans = new HashMap<>();
        for (SchPlan p : planMapper.selectBatchIds(activePlanIds)) {
            plans.put(p.getId(), p);
        }
        for (SchAssignment a : rows) {
            if (a.getWorkDate() == null) {
                continue;
            }
            SchShiftTemplate s = shifts.get(a.getShiftId());
            if (s == null) {
                continue;
            }
            if (overlapsLeave(lv, s, shifts)) {
                Conflict c = new Conflict();
                c.assignment = a;
                c.plan = plans.get(a.getPlanId());
                c.shift = s;
                out.add(c);
            }
        }
        return out;
    }

    private boolean overlapsLeave(SchLeaveRequest lv, SchShiftTemplate s, Map<Long, SchShiftTemplate> shifts) {
        List<int[]> shiftSegs = contextService.parseIntervals(s);
        boolean hasTime = StringUtils.hasText(lv.getStartTime()) && StringUtils.hasText(lv.getEndTime());
        int ls = hasTime ? SchConstants.parseMinutes(lv.getStartTime()) : 0;
        int le = hasTime ? SchConstants.parseMinutes(lv.getEndTime()) : 1440;
        if (!hasTime) {
            ls = 0;
            le = 1440;
        } else if (le <= ls) {
            le += 1440;
        }
        // 班次可能跨天：从请假开始前一天开始检查
        for (LocalDate d = lv.getStartDate().minusDays(1); !d.isAfter(lv.getEndDate()); d = d.plusDays(1)) {
            long base = d.toEpochDay() * 1440L;
            for (int[] seg : shiftSegs) {
                long ss = base + seg[0];
                long se = base + seg[1];
                // 与请假日区间逐日比较（请假跨中午等自定义时间按天生效）
                for (LocalDate ld = lv.getStartDate(); !ld.isAfter(lv.getEndDate()); ld = ld.plusDays(1)) {
                    long lb = ld.toEpochDay() * 1440L;
                    long lstart = lb + ls;
                    long lend = lb + le;
                    if (ss < lend && lstart < se) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private SchVos.LeaveVo toVo(SchLeaveRequest lv, Map<Long, SchPerson> persons,
                                Set<Long> activePlanIds, Map<Long, SchShiftTemplate> shifts) {
        SchVos.LeaveVo vo = new SchVos.LeaveVo();
        vo.setId(lv.getId());
        vo.setPersonId(lv.getPersonId());
        SchPerson p = persons.get(lv.getPersonId());
        vo.setPersonName(p == null ? null : p.getName());
        if (p != null && p.getTeamId() != null) {
            SchTeam t = teamMapper.selectById(p.getTeamId());
            vo.setTeamName(t == null ? null : t.getName());
        }
        if (p != null && p.getPrimaryPositionId() != null) {
            SchPosition pos = positionMapper.selectById(p.getPrimaryPositionId());
            vo.setPositionName(pos == null ? null : pos.getName());
        }
        vo.setLeaveType(lv.getLeaveType());
        vo.setLeaveTypeLabel(SchConstants.label(SchConstants.LEAVE_TYPES, lv.getLeaveType()));
        vo.setStartDate(lv.getStartDate());
        vo.setEndDate(lv.getEndDate());
        if (lv.getStartDate() != null && lv.getEndDate() != null) {
            vo.setDays((int) (ChronoUnit.DAYS.between(lv.getStartDate(), lv.getEndDate()) + 1));
        }
        vo.setStartTime(lv.getStartTime());
        vo.setEndTime(lv.getEndTime());
        vo.setReason(lv.getReason());
        vo.setStatus(lv.getStatus());
        vo.setStatusLabel(SchConstants.label(SchConstants.LEAVE_STATUS, lv.getStatus()));
        vo.setApproverId(lv.getApproverId());
        vo.setApproverName(lv.getApproverId() == null ? null : userService.nameMap(List.of(lv.getApproverId())).get(lv.getApproverId()));
        vo.setApprovedAt(lv.getApprovedAt());
        vo.setApproveRemark(lv.getApproveRemark());
        vo.setAttachment(lv.getAttachment());
        vo.setCreatedAt(lv.getCreatedAt());
        if ("APPROVED".equals(lv.getStatus())) {
            List<Conflict> conflicts = conflictsOf(lv, activePlanIds, shifts);
            vo.setConflictCount(conflicts.size());
            List<String> texts = new ArrayList<>();
            for (Conflict c : conflicts) {
                SchShiftTemplate s = c.shift;
                String timeText = s == null ? "" : (" " + s.getStartTime() + "-" + s.getEndTime());
                String planText = c.plan == null ? "" : "（" + c.plan.getName() + " "
                        + SchConstants.label(SchConstants.PLAN_STATUS, c.plan.getStatus()) + "）";
                texts.add(c.assignment.getWorkDate() + " " + (s == null ? "班次" : s.getName()) + timeText + planText);
            }
            vo.setConflictTexts(texts);
        } else {
            vo.setConflictCount(0);
        }
        return vo;
    }

    /** 查询某请假单造成的冲突文本（不依赖 VO，供其它场景复用） */
    public List<String> conflictTexts(SchLeaveRequest lv) {
        List<String> texts = new ArrayList<>();
        for (Conflict c : conflictsOf(lv, planService.activePlanIds(), loadShiftMap())) {
            texts.add(c.assignment.getWorkDate() + " " + (c.shift == null ? "班次" : c.shift.getName()));
        }
        return texts;
    }

    /** 校验请假单归属（员工自助取消用） */
    public void checkOwner(SchLeaveRequest lv, Long personId) {
        if (!Objects.equals(lv.getPersonId(), personId)) {
            throw BizException.forbidden("无权操作他人的请假申请");
        }
    }
}

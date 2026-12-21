package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.PersonSaveRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPersonPosition;
import com.company.pm.schedule.entity.SchPersonQual;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchQualification;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPersonPositionMapper;
import com.company.pm.schedule.mapper.SchPersonQualMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchQualificationMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import com.company.pm.system.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 排班人员管理：班组、主岗/兼岗、资质证书、个人规则偏好、关联自助账号。 */
@Service
public class SchPersonService {

    private final SchPersonMapper mapper;
    private final SchTeamMapper teamMapper;
    private final SchPositionMapper positionMapper;
    private final SchQualificationMapper qualificationMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchPersonPositionMapper personPositionMapper;
    private final SchPersonQualMapper personQualMapper;
    private final SchAssignmentMapper assignmentMapper;
    private final UserService userService;
    private final SchChangeService changeService;

    public SchPersonService(SchPersonMapper mapper, SchTeamMapper teamMapper, SchPositionMapper positionMapper,
                            SchQualificationMapper qualificationMapper, SchShiftTemplateMapper shiftMapper,
                            SchPersonPositionMapper personPositionMapper, SchPersonQualMapper personQualMapper,
                            SchAssignmentMapper assignmentMapper, UserService userService,
                            SchChangeService changeService) {
        this.mapper = mapper;
        this.teamMapper = teamMapper;
        this.positionMapper = positionMapper;
        this.qualificationMapper = qualificationMapper;
        this.shiftMapper = shiftMapper;
        this.personPositionMapper = personPositionMapper;
        this.personQualMapper = personQualMapper;
        this.assignmentMapper = assignmentMapper;
        this.userService = userService;
        this.changeService = changeService;
    }

    public List<SchVos.PersonVo> list(Long teamId, Long positionId, String status, String keyword, Integer active) {
        LambdaQueryWrapper<SchPerson> w = new LambdaQueryWrapper<SchPerson>()
                .eq(teamId != null, SchPerson::getTeamId, teamId)
                .eq(StringUtils.hasText(status), SchPerson::getEmploymentStatus, status)
                .eq(active != null, SchPerson::getActive, active)
                .orderByAsc(SchPerson::getSortNo).orderByAsc(SchPerson::getId);
        if (positionId != null) {
            List<Long> holdIds = new ArrayList<>();
            for (SchPersonPosition pp : personPositionMapper.selectList(new LambdaQueryWrapper<SchPersonPosition>()
                    .eq(SchPersonPosition::getPositionId, positionId))) {
                holdIds.add(pp.getPersonId());
            }
            w.and(x -> {
                x.eq(SchPerson::getPrimaryPositionId, positionId);
                if (!holdIds.isEmpty()) {
                    x.or().in(SchPerson::getId, holdIds);
                }
            });
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(x -> x.like(SchPerson::getName, kw).or().like(SchPerson::getStaffNo, kw)
                    .or().like(SchPerson::getPhone, kw));
        }
        return buildVos(mapper.selectList(w));
    }

    public SchVos.PersonVo getVo(Long id) {
        List<SchVos.PersonVo> list = buildVos(List.of(getEntity(id)));
        return list.isEmpty() ? null : list.get(0);
    }

    public SchPerson getEntity(Long id) {
        SchPerson p = mapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("人员不存在或已删除");
        }
        return p;
    }

    public SchPerson findByUserId(Long userId) {
        if (userId == null) {
            return null;
        }
        return mapper.selectOne(new LambdaQueryWrapper<SchPerson>().eq(SchPerson::getUserId, userId).last("LIMIT 1"));
    }

    public List<Map<String, Object>> userOptions() {
        return userService.options();
    }

    public List<SchVos.PersonVo> buildVos(List<SchPerson> persons) {
        if (persons == null || persons.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> teamNames = new HashMap<>();
        for (SchTeam t : teamMapper.selectList(null)) {
            teamNames.put(t.getId(), t.getName());
        }
        Map<Long, String> posNames = new HashMap<>();
        for (SchPosition p : positionMapper.selectList(null)) {
            posNames.put(p.getId(), p.getName());
        }
        Map<Long, String> shiftNames = new HashMap<>();
        for (SchShiftTemplate s : shiftMapper.selectList(null)) {
            shiftNames.put(s.getId(), s.getName());
        }
        Map<Long, SchQualification> quals = new HashMap<>();
        for (SchQualification q : qualificationMapper.selectList(null)) {
            quals.put(q.getId(), q);
        }
        Set<Long> userIds = new HashSet<>();
        for (SchPerson p : persons) {
            if (p.getUserId() != null) {
                userIds.add(p.getUserId());
            }
        }
        Map<Long, String> userNames = userIds.isEmpty() ? Map.of() : userService.nameMap(userIds);

        Map<Long, List<Long>> personPositions = new HashMap<>();
        for (SchPersonPosition pp : personPositionMapper.selectList(null)) {
            personPositions.computeIfAbsent(pp.getPersonId(), k -> new ArrayList<>()).add(pp.getPositionId());
        }
        Map<Long, List<SchPersonQual>> personQuals = new HashMap<>();
        for (SchPersonQual q : personQualMapper.selectList(null)) {
            personQuals.computeIfAbsent(q.getPersonId(), k -> new ArrayList<>()).add(q);
        }

        LocalDate today = LocalDate.now();
        List<SchVos.PersonVo> out = new ArrayList<>();
        for (SchPerson p : persons) {
            SchVos.PersonVo vo = new SchVos.PersonVo();
            vo.setId(p.getId());
            vo.setName(p.getName());
            vo.setStaffNo(p.getStaffNo());
            vo.setPhone(p.getPhone());
            vo.setTeamId(p.getTeamId());
            vo.setTeamName(p.getTeamId() == null ? null : teamNames.get(p.getTeamId()));
            vo.setPrimaryPositionId(p.getPrimaryPositionId());
            vo.setPrimaryPositionName(p.getPrimaryPositionId() == null ? null : posNames.get(p.getPrimaryPositionId()));
            vo.setEmploymentStatus(p.getEmploymentStatus());
            vo.setEmploymentStatusLabel(SchConstants.label(SchConstants.EMPLOYMENT_STATUS, p.getEmploymentStatus()));
            vo.setHireDate(p.getHireDate());
            vo.setAllowNight(p.getAllowNight());
            vo.setPreferredShiftId(p.getPreferredShiftId());
            vo.setPreferredShiftName(p.getPreferredShiftId() == null ? null : shiftNames.get(p.getPreferredShiftId()));
            vo.setHolidayWork(p.getHolidayWork());
            vo.setMaxWeeklyHours(p.getMaxWeeklyHours());
            vo.setMaxContinuousDays(p.getMaxContinuousDays());
            vo.setMinRestHours(p.getMinRestHours());
            vo.setUserId(p.getUserId());
            vo.setUserName(p.getUserId() == null ? null : userNames.get(p.getUserId()));
            vo.setSortNo(p.getSortNo());
            vo.setActive(p.getActive());
            vo.setRemark(p.getRemark());

            Set<Long> posIds = new LinkedHashSet<>();
            if (p.getPrimaryPositionId() != null) {
                posIds.add(p.getPrimaryPositionId());
            }
            posIds.addAll(personPositions.getOrDefault(p.getId(), List.of()));
            for (Long pid : posIds) {
                vo.getPositionIds().add(pid);
                vo.getPositionNames().add(posNames.getOrDefault(pid, "-"));
            }

            List<SchPersonQual> qs = new ArrayList<>(personQuals.getOrDefault(p.getId(), List.of()));
            qs.sort((a, b) -> Long.compare(a.getId(), b.getId()));
            for (SchPersonQual q : qs) {
                SchVos.PersonQualVo qv = new SchVos.PersonQualVo();
                qv.setId(q.getId());
                qv.setQualificationId(q.getQualificationId());
                SchQualification def = quals.get(q.getQualificationId());
                qv.setQualificationName(def == null ? "-" : def.getName());
                qv.setQualificationCode(def == null ? null : def.getCode());
                qv.setCertNo(q.getCertNo());
                qv.setValidFrom(q.getValidFrom());
                qv.setValidTo(q.getValidTo());
                qv.setStatus(q.getStatus());
                boolean expired = "REVOKED".equals(q.getStatus())
                        || (q.getValidTo() != null && q.getValidTo().isBefore(today));
                qv.setExpired(expired);
                qv.setDaysToExpire(q.getValidTo() == null ? null : ChronoUnit.DAYS.between(today, q.getValidTo()));
                qv.setRemark(q.getRemark());
                vo.getQuals().add(qv);
            }
            out.add(vo);
        }
        return out;
    }

    @Transactional
    public Long create(PersonSaveRequest req) {
        validate(req, null);
        SchPerson p = new SchPerson();
        apply(p, req);
        mapper.insert(p);
        saveRelations(p, req);
        return p.getId();
    }

    @Transactional
    public void update(Long id, PersonSaveRequest req) {
        SchPerson p = getEntity(id);
        String oldStatus = p.getEmploymentStatus();
        validate(req, id);
        apply(p, req);
        RowGuard.updated(mapper.updateById(p), "人员已被他人修改，请刷新后重试");
        saveRelations(p, req);
        // 在职状态变化（离职/借调/停用）自动发起变更请求与影响分析（失败不影响人员保存）
        if (!java.util.Objects.equals(oldStatus, p.getEmploymentStatus())) {
            try {
                changeService.onPersonStatusChanged(p.getId(), oldStatus, p.getEmploymentStatus());
            } catch (Exception ignored) {
                // 关联排班不存在等场景不阻断人员资料保存
            }
        }
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long used = assignmentMapper.selectCount(new LambdaQueryWrapper<SchAssignment>().eq(SchAssignment::getPersonId, id));
        if (used != null && used > 0) {
            throw BizException.conflict("该人员已有排班记录，不可删除（离职/停用请改人员状态）");
        }
        personPositionMapper.deleteByPerson(id);
        personQualMapper.deleteByPerson(id);
        RowGuard.deleted(mapper.deleteById(id), "人员不存在或已删除");
    }

    private void validate(PersonSaveRequest req, Long excludeId) {
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw BizException.param("人员姓名不能为空");
        }
        if (req.getPrimaryPositionId() == null) {
            throw BizException.param("请选择主岗");
        }
        if (positionMapper.selectById(req.getPrimaryPositionId()) == null) {
            throw BizException.param("主岗不存在");
        }
        String status = StringUtils.hasText(req.getEmploymentStatus()) ? req.getEmploymentStatus() : "ACTIVE";
        if (!SchConstants.EMPLOYMENT_STATUS.containsKey(status)) {
            throw BizException.param("人员状态不合法：" + status);
        }
        if (req.getTeamId() != null && teamMapper.selectById(req.getTeamId()) == null) {
            throw BizException.param("所属班组不存在");
        }
        if (req.getPreferredShiftId() != null && shiftMapper.selectById(req.getPreferredShiftId()) == null) {
            throw BizException.param("偏好班次不存在");
        }
        if (req.getMaxWeeklyHours() != null && req.getMaxWeeklyHours() < 0) {
            throw BizException.param("周最大工时不能为负数");
        }
        if (req.getMaxContinuousDays() != null && req.getMaxContinuousDays() < 0) {
            throw BizException.param("最大连续工作天数不能为负数");
        }
        if (req.getMinRestHours() != null && req.getMinRestHours() < 0) {
            throw BizException.param("最小休息小时不能为负数");
        }
        if (req.getUserId() != null) {
            if (userService.getById(req.getUserId()) == null) {
                throw BizException.param("关联登录账号不存在");
            }
            Long linked = mapper.selectCount(new LambdaQueryWrapper<SchPerson>()
                    .eq(SchPerson::getUserId, req.getUserId())
                    .ne(excludeId != null, SchPerson::getId, excludeId));
            if (linked != null && linked > 0) {
                throw BizException.conflict("该登录账号已关联其他排班人员");
            }
        }
        Set<Long> posIds = new LinkedHashSet<>();
        posIds.add(req.getPrimaryPositionId());
        if (req.getPositionIds() != null) {
            posIds.addAll(req.getPositionIds());
        }
        for (Long pid : posIds) {
            if (pid != null && positionMapper.selectById(pid) == null) {
                throw BizException.param("可任岗位不存在（id=" + pid + "）");
            }
        }
        if (req.getQuals() != null) {
            for (PersonSaveRequest.QualItem q : req.getQuals()) {
                if (q.getQualificationId() == null) {
                    throw BizException.param("资质证书必须选择资质类型");
                }
                if (qualificationMapper.selectById(q.getQualificationId()) == null) {
                    throw BizException.param("资质类型不存在（id=" + q.getQualificationId() + "）");
                }
                if (q.getValidFrom() != null && q.getValidTo() != null && q.getValidTo().isBefore(q.getValidFrom())) {
                    throw BizException.param("资质有效期止不能早于有效期起");
                }
            }
        }
    }

    private void apply(SchPerson p, PersonSaveRequest req) {
        p.setName(req.getName().trim());
        p.setStaffNo(trimToNull(req.getStaffNo()));
        p.setPhone(trimToNull(req.getPhone()));
        p.setTeamId(req.getTeamId());
        p.setPrimaryPositionId(req.getPrimaryPositionId());
        p.setEmploymentStatus(StringUtils.hasText(req.getEmploymentStatus()) ? req.getEmploymentStatus() : "ACTIVE");
        p.setHireDate(req.getHireDate());
        p.setAllowNight(req.getAllowNight() == null ? 1 : req.getAllowNight());
        p.setPreferredShiftId(req.getPreferredShiftId());
        p.setHolidayWork(req.getHolidayWork() == null ? 1 : req.getHolidayWork());
        p.setMaxWeeklyHours(req.getMaxWeeklyHours());
        p.setMaxContinuousDays(req.getMaxContinuousDays());
        p.setMinRestHours(req.getMinRestHours());
        p.setUserId(req.getUserId());
        p.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        p.setActive(req.getActive() == null ? 1 : req.getActive());
        p.setRemark(req.getRemark());
    }

    private void saveRelations(SchPerson p, PersonSaveRequest req) {
        // 岗位关系（含主岗）整单覆盖
        personPositionMapper.deleteByPerson(p.getId());
        Set<Long> posIds = new LinkedHashSet<>();
        posIds.add(p.getPrimaryPositionId());
        if (req.getPositionIds() != null) {
            for (Long pid : req.getPositionIds()) {
                if (pid != null) {
                    posIds.add(pid);
                }
            }
        }
        for (Long pid : posIds) {
            SchPersonPosition pp = new SchPersonPosition();
            pp.setPersonId(p.getId());
            pp.setPositionId(pid);
            pp.setPrimaryFlag(Objects.equals(pid, p.getPrimaryPositionId()) ? 1 : 0);
            personPositionMapper.insert(pp);
        }
        // 资质证书整单覆盖
        personQualMapper.deleteByPerson(p.getId());
        if (req.getQuals() != null) {
            for (PersonSaveRequest.QualItem item : req.getQuals()) {
                SchPersonQual q = new SchPersonQual();
                q.setPersonId(p.getId());
                q.setQualificationId(item.getQualificationId());
                q.setCertNo(trimToNull(item.getCertNo()));
                q.setValidFrom(item.getValidFrom());
                q.setValidTo(item.getValidTo());
                q.setStatus("REVOKED".equals(item.getStatus()) ? "REVOKED" : "VALID");
                q.setRemark(item.getRemark());
                personQualMapper.insert(q);
            }
        }
    }

    private String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}

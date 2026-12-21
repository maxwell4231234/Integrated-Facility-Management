package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchCoverageDemand;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPersonPosition;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchQualification;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchCoverageDemandMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPersonPositionMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchQualificationMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 岗位管理（排班维度，可要求持证、是否允许兼岗）。 */
@Service
public class SchPositionService {

    private final SchPositionMapper mapper;
    private final SchTeamMapper teamMapper;
    private final SchQualificationMapper qualificationMapper;
    private final SchPersonMapper personMapper;
    private final SchPersonPositionMapper personPositionMapper;
    private final SchCoverageDemandMapper coverageMapper;
    private final SchAssignmentMapper assignmentMapper;

    public SchPositionService(SchPositionMapper mapper, SchTeamMapper teamMapper,
                              SchQualificationMapper qualificationMapper, SchPersonMapper personMapper,
                              SchPersonPositionMapper personPositionMapper, SchCoverageDemandMapper coverageMapper,
                              SchAssignmentMapper assignmentMapper) {
        this.mapper = mapper;
        this.teamMapper = teamMapper;
        this.qualificationMapper = qualificationMapper;
        this.personMapper = personMapper;
        this.personPositionMapper = personPositionMapper;
        this.coverageMapper = coverageMapper;
        this.assignmentMapper = assignmentMapper;
    }

    public List<SchVos.PositionVo> list(Boolean schedulableOnly, Long teamId, Integer active) {
        List<SchPosition> list = mapper.selectList(new LambdaQueryWrapper<SchPosition>()
                .eq(Boolean.TRUE.equals(schedulableOnly), SchPosition::getSchedulable, 1)
                .eq(teamId != null, SchPosition::getTeamId, teamId)
                .eq(active != null, SchPosition::getActive, active)
                .orderByAsc(SchPosition::getSortNo).orderByAsc(SchPosition::getId));
        Map<Long, String> teamNames = new HashMap<>();
        for (SchTeam t : teamMapper.selectList(null)) {
            teamNames.put(t.getId(), t.getName());
        }
        Map<Long, String> qualNames = new HashMap<>();
        for (SchQualification q : qualificationMapper.selectList(null)) {
            qualNames.put(q.getId(), q.getName());
        }
        Map<Long, Integer> counts = new HashMap<>();
        for (SchPersonPosition pp : personPositionMapper.selectList(null)) {
            counts.merge(pp.getPositionId(), 1, Integer::sum);
        }
        List<SchVos.PositionVo> out = new ArrayList<>();
        for (SchPosition p : list) {
            SchVos.PositionVo vo = new SchVos.PositionVo();
            vo.setId(p.getId());
            vo.setName(p.getName());
            vo.setTeamId(p.getTeamId());
            vo.setTeamName(p.getTeamId() == null ? null : teamNames.get(p.getTeamId()));
            vo.setHeadcount(p.getHeadcount());
            vo.setSchedulable(p.getSchedulable());
            vo.setRequireCert(p.getRequireCert());
            vo.setQualificationId(p.getQualificationId());
            vo.setQualificationName(p.getQualificationId() == null ? null : qualNames.get(p.getQualificationId()));
            vo.setAllowMultiPosition(p.getAllowMultiPosition());
            vo.setMaxNightStreak(p.getMaxNightStreak());
            vo.setMinRestHours(p.getMinRestHours());
            vo.setSortNo(p.getSortNo());
            vo.setActive(p.getActive());
            vo.setRemark(p.getRemark());
            vo.setPersonCount(counts.getOrDefault(p.getId(), 0));
            out.add(vo);
        }
        return out;
    }

    public SchPosition getEntity(Long id) {
        SchPosition p = mapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("岗位不存在或已删除");
        }
        return p;
    }

    @Transactional
    public Long create(SchPosition req) {
        validate(req, null);
        SchPosition p = new SchPosition();
        apply(p, req);
        mapper.insert(p);
        return p.getId();
    }

    @Transactional
    public void update(Long id, SchPosition req) {
        SchPosition p = getEntity(id);
        validate(req, id);
        apply(p, req);
        RowGuard.updated(mapper.updateById(p), "岗位已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long pp = personPositionMapper.selectCount(new LambdaQueryWrapper<SchPersonPosition>()
                .eq(SchPersonPosition::getPositionId, id));
        Long primary = personMapper.selectCount(new LambdaQueryWrapper<SchPerson>().eq(SchPerson::getPrimaryPositionId, id));
        if ((pp != null && pp > 0) || (primary != null && primary > 0)) {
            throw BizException.conflict("还有人员挂着该岗位，请先调整人员岗位后再删除");
        }
        Long cov = coverageMapper.selectCount(new LambdaQueryWrapper<SchCoverageDemand>()
                .eq(SchCoverageDemand::getPositionId, id));
        if (cov != null && cov > 0) {
            throw BizException.conflict("覆盖需求仍引用该岗位，请先删除相关需求");
        }
        Long asg = assignmentMapper.selectCount(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPositionId, id));
        if (asg != null && asg > 0) {
            throw BizException.conflict("历史排班中仍引用该岗位，不可删除（可改为停用）");
        }
        RowGuard.deleted(mapper.deletePhysical(id), "岗位不存在或已删除");
    }

    private void validate(SchPosition req, Long excludeId) {
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw BizException.param("岗位名称不能为空");
        }
        String name = req.getName().trim();
        Long dup = mapper.selectCount(new LambdaQueryWrapper<SchPosition>()
                .eq(SchPosition::getName, name)
                .ne(excludeId != null, SchPosition::getId, excludeId));
        if (dup != null && dup > 0) {
            throw BizException.conflict("岗位名称已存在：" + name);
        }
        if (req.getTeamId() != null && teamMapper.selectById(req.getTeamId()) == null) {
            throw BizException.param("所属班组不存在");
        }
        if (req.getHeadcount() != null && req.getHeadcount() < 0) {
            throw BizException.param("编制人数不能为负数");
        }
        if (req.getRequireCert() != null && req.getRequireCert() == 1 && req.getQualificationId() == null) {
            throw BizException.param("持证岗位必须选择所需资质类型");
        }
        if (req.getQualificationId() != null && qualificationMapper.selectById(req.getQualificationId()) == null) {
            throw BizException.param("所需资质类型不存在");
        }
        if (req.getMaxNightStreak() != null && req.getMaxNightStreak() < 0) {
            throw BizException.param("最大连续夜班不能为负数");
        }
        if (req.getMinRestHours() != null && req.getMinRestHours() < 0) {
            throw BizException.param("最小休息小时不能为负数");
        }
    }

    private void apply(SchPosition p, SchPosition req) {
        p.setName(req.getName().trim());
        p.setTeamId(req.getTeamId());
        p.setHeadcount(req.getHeadcount() == null ? 1 : req.getHeadcount());
        p.setSchedulable(req.getSchedulable() == null ? 1 : req.getSchedulable());
        p.setRequireCert((req.getRequireCert() != null && req.getRequireCert() == 1) ? 1 : 0);
        p.setQualificationId(req.getQualificationId());
        p.setAllowMultiPosition(req.getAllowMultiPosition() == null ? 1 : req.getAllowMultiPosition());
        p.setMaxNightStreak(req.getMaxNightStreak() == null ? 3 : req.getMaxNightStreak());
        p.setMinRestHours(req.getMinRestHours() == null ? 11 : req.getMinRestHours());
        p.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        p.setActive(req.getActive() == null ? 1 : req.getActive());
        p.setRemark(req.getRemark());
    }
}

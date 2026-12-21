package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 班组管理。 */
@Service
public class SchTeamService {

    private final SchTeamMapper mapper;
    private final SchPersonMapper personMapper;
    private final SchPositionMapper positionMapper;

    public SchTeamService(SchTeamMapper mapper, SchPersonMapper personMapper, SchPositionMapper positionMapper) {
        this.mapper = mapper;
        this.personMapper = personMapper;
        this.positionMapper = positionMapper;
    }

    public List<SchVos.TeamVo> list() {
        List<SchTeam> teams = mapper.selectList(new LambdaQueryWrapper<SchTeam>()
                .orderByAsc(SchTeam::getSortNo).orderByAsc(SchTeam::getId));
        List<SchPerson> persons = personMapper.selectList(null);
        Map<Long, String> personNames = new HashMap<>();
        Map<Long, Integer> counts = new HashMap<>();
        for (SchPerson p : persons) {
            personNames.put(p.getId(), p.getName());
            if (p.getTeamId() != null) {
                counts.merge(p.getTeamId(), 1, Integer::sum);
            }
        }
        List<SchVos.TeamVo> out = new ArrayList<>();
        for (SchTeam t : teams) {
            SchVos.TeamVo vo = new SchVos.TeamVo();
            vo.setId(t.getId());
            vo.setName(t.getName());
            vo.setTeamType(t.getTeamType());
            vo.setTeamTypeLabel(SchConstants.label(SchConstants.TEAM_TYPES, t.getTeamType()));
            vo.setLeaderStaffId(t.getLeaderStaffId());
            vo.setLeaderName(t.getLeaderStaffId() == null ? null : personNames.get(t.getLeaderStaffId()));
            vo.setMemberCount(counts.getOrDefault(t.getId(), 0));
            vo.setSortNo(t.getSortNo());
            vo.setActive(t.getActive());
            vo.setRemark(t.getRemark());
            out.add(vo);
        }
        return out;
    }

    public SchTeam getEntity(Long id) {
        SchTeam t = mapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("班组不存在或已删除");
        }
        return t;
    }

    @Transactional
    public Long create(SchTeam req) {
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw BizException.param("班组名称不能为空");
        }
        String name = req.getName().trim();
        checkName(name, null);
        SchTeam t = new SchTeam();
        t.setName(name);
        t.setTeamType(normalizeType(req.getTeamType()));
        validateLeader(req.getLeaderStaffId());
        t.setLeaderStaffId(req.getLeaderStaffId());
        t.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        t.setActive(req.getActive() == null ? 1 : req.getActive());
        t.setRemark(req.getRemark());
        mapper.insert(t);
        return t.getId();
    }

    @Transactional
    public void update(Long id, SchTeam req) {
        SchTeam t = getEntity(id);
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw BizException.param("班组名称不能为空");
        }
        String name = req.getName().trim();
        checkName(name, id);
        if (req.getLeaderStaffId() != null) {
            validateLeader(req.getLeaderStaffId());
        }
        t.setName(name);
        t.setTeamType(normalizeType(req.getTeamType()));
        t.setLeaderStaffId(req.getLeaderStaffId());
        if (req.getSortNo() != null) {
            t.setSortNo(req.getSortNo());
        }
        if (req.getActive() != null) {
            t.setActive(req.getActive());
        }
        t.setRemark(req.getRemark());
        RowGuard.updated(mapper.updateById(t), "班组已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long persons = personMapper.selectCount(new LambdaQueryWrapper<SchPerson>().eq(SchPerson::getTeamId, id));
        if (persons != null && persons > 0) {
            throw BizException.conflict("班组下还有 " + persons + " 名人员，请先调整人员班组");
        }
        Long positions = positionMapper.selectCount(new LambdaQueryWrapper<SchPosition>().eq(SchPosition::getTeamId, id));
        if (positions != null && positions > 0) {
            throw BizException.conflict("班组下还有 " + positions + " 个岗位，请先调整岗位所属班组");
        }
        RowGuard.deleted(mapper.deletePhysical(id), "班组不存在或已删除");
    }

    private String normalizeType(String type) {
        if (!StringUtils.hasText(type)) {
            return "OTHER";
        }
        if (!SchConstants.TEAM_TYPES.containsKey(type)) {
            throw BizException.param("班组类型不合法：" + type);
        }
        return type;
    }

    private void validateLeader(Long leaderId) {
        if (leaderId != null && personMapper.selectById(leaderId) == null) {
            throw BizException.param("负责人不存在");
        }
    }

    private void checkName(String name, Long excludeId) {
        Long cnt = mapper.selectCount(new LambdaQueryWrapper<SchTeam>()
                .eq(SchTeam::getName, name)
                .ne(excludeId != null, SchTeam::getId, excludeId));
        if (cnt != null && cnt > 0) {
            throw BizException.conflict("班组名称已存在：" + name);
        }
    }
}

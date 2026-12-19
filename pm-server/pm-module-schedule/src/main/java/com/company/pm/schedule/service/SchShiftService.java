package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.schedule.dto.request.ShiftSaveRequest;
import com.company.pm.schedule.dto.vo.ShiftVo;
import com.company.pm.schedule.entity.SchSchedule;
import com.company.pm.schedule.entity.SchShift;
import com.company.pm.schedule.mapper.SchDemandMapper;
import com.company.pm.schedule.mapper.SchScheduleMapper;
import com.company.pm.schedule.mapper.SchShiftMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/** 班次。每班需求人数挂在班次上，生成排班按它对人数、算缺口。 */
@Service
public class SchShiftService {

    private final SchShiftMapper shiftMapper;
    private final SchScheduleMapper scheduleMapper;
    private final SchDemandMapper demandMapper;

    public SchShiftService(SchShiftMapper shiftMapper, SchScheduleMapper scheduleMapper,
                           SchDemandMapper demandMapper) {
        this.shiftMapper = shiftMapper;
        this.scheduleMapper = scheduleMapper;
        this.demandMapper = demandMapper;
    }

    public List<SchShift> listActive() {
        return shiftMapper.selectList(new LambdaQueryWrapper<SchShift>()
                .eq(SchShift::getActive, 1)
                .orderByAsc(SchShift::getSortNo).orderByAsc(SchShift::getId));
    }

    public List<ShiftVo> list() {
        return toVos(shiftMapper.selectList(new LambdaQueryWrapper<SchShift>()
                .orderByAsc(SchShift::getSortNo).orderByAsc(SchShift::getId)));
    }

    public List<ShiftVo> toVos(List<SchShift> shifts) {
        List<ShiftVo> vos = new ArrayList<>();
        for (SchShift s : shifts) {
            vos.add(toVo(s));
        }
        return vos;
    }

    public ShiftVo toVo(SchShift s) {
        ShiftVo vo = new ShiftVo();
        vo.setId(s.getId());
        vo.setName(s.getName());
        vo.setShortName(StringUtils.hasText(s.getShortName()) ? s.getShortName() : firstChar(s.getName()));
        vo.setStartTime(s.getStartTime());
        vo.setEndTime(s.getEndTime());
        vo.setTimeLabel(ShiftVo.label(s.getStartTime(), s.getEndTime(), s.getCrossDay()));
        vo.setCrossDay(s.getCrossDay());
        vo.setColor(StringUtils.hasText(s.getColor()) ? s.getColor() : "#409eff");
        vo.setRequiredCount(s.getRequiredCount());
        vo.setSortNo(s.getSortNo());
        vo.setActive(s.getActive());
        vo.setRemark(s.getRemark());
        return vo;
    }

    private String firstChar(String name) {
        return StringUtils.hasText(name) ? name.substring(0, 1) : "班";
    }

    public SchShift getEntity(Long id) {
        SchShift s = shiftMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("班次不存在或已删除");
        }
        return s;
    }

    @Transactional
    public Long create(ShiftSaveRequest req) {
        checkName(req.getName().trim(), null);
        SchShift s = new SchShift();
        apply(s, req);
        shiftMapper.insert(s);
        AuditContext.setTargetId(s.getId());
        return s.getId();
    }

    @Transactional
    public void update(Long id, ShiftSaveRequest req) {
        SchShift s = getEntity(id);
        checkName(req.getName().trim(), id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(s), 2000));
        AuditContext.setTargetId(id);
        apply(s, req);
        RowGuard.updated(shiftMapper.updateById(s), "班次已被他人修改，请刷新后重试");
        AuditContext.setAfter(JsonUtils.toJsonQuietly(toVo(s), 2000));
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long used = scheduleMapper.selectCount(new LambdaQueryWrapper<SchSchedule>().eq(SchSchedule::getShiftId, id));
        if (used != null && used > 0) {
            throw BizException.conflict("该班次已被 " + used + " 个排班格使用，请先调整排班或停用该班次");
        }
        AuditContext.setTargetId(id);
        // 同步清掉该班次在各岗位上的需求行，避免 sch_demand 留下孤儿
        demandMapper.deleteByShift(id);
        shiftMapper.deletePhysical(id);
    }

    private void checkName(String name, Long excludeId) {
        SchShift exists = shiftMapper.selectOne(new LambdaQueryWrapper<SchShift>()
                .eq(SchShift::getName, name).last("LIMIT 1"));
        if (exists != null && !exists.getId().equals(excludeId)) {
            throw BizException.conflict("班次「" + name + "」已存在");
        }
    }

    private void apply(SchShift s, ShiftSaveRequest req) {
        s.setName(req.getName().trim());
        s.setShortName(StringUtils.hasText(req.getShortName()) ? req.getShortName().trim() : firstChar(req.getName().trim()));
        s.setStartTime(req.getStartTime());
        s.setEndTime(req.getEndTime());
        s.setCrossDay(req.getCrossDay() == null ? 0 : req.getCrossDay());
        s.setColor(StringUtils.hasText(req.getColor()) ? req.getColor() : "#409eff");
        s.setRequiredCount(req.getRequiredCount() == null || req.getRequiredCount() < 1 ? 1 : req.getRequiredCount());
        s.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        s.setActive(req.getActive() == null ? 1 : req.getActive());
        s.setRemark(req.getRemark());
    }
}

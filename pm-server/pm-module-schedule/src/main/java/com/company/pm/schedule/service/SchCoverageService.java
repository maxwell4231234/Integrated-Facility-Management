package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.engine.SolveInput;
import com.company.pm.schedule.entity.SchCoverageDemand;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.mapper.SchCoverageDemandMapper;
import com.company.pm.schedule.mapper.SchHolidayMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import lombok.Data;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 岗位覆盖需求：CRUD + 周期模板展开。 */
@Service
public class SchCoverageService {

    private final SchCoverageDemandMapper mapper;
    private final SchPositionMapper positionMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchTeamMapper teamMapper;
    private final SchHolidayMapper holidayMapper;

    public SchCoverageService(SchCoverageDemandMapper mapper, SchPositionMapper positionMapper,
                              SchShiftTemplateMapper shiftMapper, SchTeamMapper teamMapper,
                              SchHolidayMapper holidayMapper) {
        this.mapper = mapper;
        this.positionMapper = positionMapper;
        this.shiftMapper = shiftMapper;
        this.teamMapper = teamMapper;
        this.holidayMapper = holidayMapper;
    }

    public List<SchVos.DemandVo> list(Long positionId, Long shiftTemplateId, Boolean schedulableOnly, Integer active) {
        List<SchCoverageDemand> list = mapper.selectList(new LambdaQueryWrapper<SchCoverageDemand>()
                .eq(positionId != null, SchCoverageDemand::getPositionId, positionId)
                .eq(shiftTemplateId != null, SchCoverageDemand::getShiftTemplateId, shiftTemplateId)
                .eq(active != null, SchCoverageDemand::getActive, active)
                .orderByAsc(SchCoverageDemand::getDateFrom)
                .orderByAsc(SchCoverageDemand::getId));
        Map<Long, SchPosition> positions = new HashMap<>();
        for (SchPosition p : positionMapper.selectList(null)) {
            positions.put(p.getId(), p);
        }
        Map<Long, SchShiftTemplate> shifts = new HashMap<>();
        for (SchShiftTemplate s : shiftMapper.selectList(null)) {
            shifts.put(s.getId(), s);
        }
        Map<Long, String> teamNames = new HashMap<>();
        for (SchTeam t : teamMapper.selectList(null)) {
            teamNames.put(t.getId(), t.getName());
        }
        List<SchVos.DemandVo> out = new ArrayList<>();
        for (SchCoverageDemand d : list) {
            SchPosition p = positions.get(d.getPositionId());
            if (Boolean.TRUE.equals(schedulableOnly) && (p == null || p.getSchedulable() == null || p.getSchedulable() != 1)) {
                continue;
            }
            SchShiftTemplate s = shifts.get(d.getShiftTemplateId());
            SchVos.DemandVo vo = new SchVos.DemandVo();
            vo.setId(d.getId());
            vo.setName(d.getName());
            vo.setPositionId(d.getPositionId());
            vo.setPositionName(p == null ? "-" : p.getName());
            vo.setTeamId(p == null ? null : p.getTeamId());
            vo.setTeamName(p == null || p.getTeamId() == null ? null : teamNames.get(p.getTeamId()));
            vo.setShiftTemplateId(d.getShiftTemplateId());
            vo.setShiftName(s == null ? "-" : s.getName());
            vo.setShiftShortName(s == null ? null : s.getShortName());
            vo.setShiftColor(s == null ? null : s.getColor());
            String st = StringUtils.hasText(d.getStartTime()) ? d.getStartTime() : (s == null ? "" : s.getStartTime());
            String et = StringUtils.hasText(d.getEndTime()) ? d.getEndTime() : (s == null ? "" : s.getEndTime());
            vo.setStartTime(st);
            vo.setEndTime(et);
            String timeLabel = (st == null ? "" : st) + "-" + (et == null ? "" : et);
            if (s != null && s.getCrossDay() != null && s.getCrossDay() == 1) {
                timeLabel += "（次日）";
            }
            vo.setTimeLabel(timeLabel);
            vo.setMinCount(d.getMinCount());
            vo.setMaxCount(d.getMaxCount());
            vo.setPriority(d.getPriority());
            vo.setAllowOverstaff(d.getAllowOverstaff());
            vo.setTemplateType(d.getTemplateType());
            vo.setTemplateTypeLabel(SchConstants.label(SchConstants.TEMPLATE_TYPES, d.getTemplateType()));
            vo.setWeekdays(d.getWeekdays());
            vo.setDateFrom(d.getDateFrom());
            vo.setDateTo(d.getDateTo());
            vo.setActive(d.getActive());
            vo.setRemark(d.getRemark());
            out.add(vo);
        }
        return out;
    }

    public SchCoverageDemand getEntity(Long id) {
        SchCoverageDemand d = mapper.selectById(id);
        if (d == null) {
            throw BizException.notFound("覆盖需求不存在或已删除");
        }
        return d;
    }

    @Transactional
    public Long create(SchCoverageDemand req) {
        normalizeAndValidate(req);
        SchCoverageDemand d = new SchCoverageDemand();
        apply(d, req);
        mapper.insert(d);
        return d.getId();
    }

    @Transactional
    public void update(Long id, SchCoverageDemand req) {
        SchCoverageDemand d = getEntity(id);
        normalizeAndValidate(req);
        apply(d, req);
        RowGuard.updated(mapper.updateById(d), "覆盖需求已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        mapper.deleteById(id);
    }

    private void normalizeAndValidate(SchCoverageDemand req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        if (req.getPositionId() == null || positionMapper.selectById(req.getPositionId()) == null) {
            throw BizException.param("请选择有效的岗位");
        }
        SchPosition pos = positionMapper.selectById(req.getPositionId());
        if (pos.getSchedulable() == null || pos.getSchedulable() != 1) {
            throw BizException.param("岗位「" + pos.getName() + "」不参与排班，不能配置覆盖需求");
        }
        if (req.getShiftTemplateId() == null) {
            throw BizException.param("请选择班次模板");
        }
        SchShiftTemplate shift = shiftMapper.selectById(req.getShiftTemplateId());
        if (shift == null) {
            throw BizException.param("班次模板不存在");
        }
        if (shift.getActive() != null && shift.getActive() != 1) {
            throw BizException.param("班次「" + shift.getName() + "」已停用，不能配置需求");
        }
        if (req.getDateFrom() == null) {
            throw BizException.param("生效开始日期不能为空");
        }
        if (req.getDateTo() != null && req.getDateTo().isBefore(req.getDateFrom())) {
            throw BizException.param("生效结束日期不能早于开始日期");
        }
        if (req.getMinCount() == null || req.getMinCount() < 0) {
            throw BizException.param("最少人数不能为负数");
        }
        if (req.getMaxCount() == null) {
            req.setMaxCount(0);
        }
        if (req.getMaxCount() < 0) {
            throw BizException.param("最多人数不能为负数（0=不限）");
        }
        if (req.getMaxCount() > 0 && req.getMaxCount() < req.getMinCount()) {
            throw BizException.param("最多人数不能小于最少人数");
        }
        String tt = StringUtils.hasText(req.getTemplateType()) ? req.getTemplateType() : "DAILY";
        if (!SchConstants.TEMPLATE_TYPES.containsKey(tt)) {
            throw BizException.param("周期模板不合法：" + tt);
        }
        req.setTemplateType(tt);
        if ("CUSTOM".equals(tt)) {
            List<Integer> days = SchConstants.parseWeekdays(req.getWeekdays());
            if (days.isEmpty()) {
                throw BizException.param("自定义周期请选择生效星期（1=周一…7=周日）");
            }
            StringBuilder sb = new StringBuilder();
            for (Integer w : days) {
                if (sb.length() > 0) {
                    sb.append(",");
                }
                sb.append(w);
            }
            req.setWeekdays(sb.toString());
        } else {
            req.setWeekdays(null);
        }
        req.setPriority(req.getPriority() == null ? 1 : req.getPriority());
        if (req.getPriority() < 0 || req.getPriority() > 99) {
            throw BizException.param("优先级应在 0-99 之间");
        }
        req.setAllowOverstaff(req.getAllowOverstaff() != null && req.getAllowOverstaff() == 1 ? 1 : 0);
        req.setActive(req.getActive() == null ? 1 : req.getActive());
        if (!StringUtils.hasText(req.getName())) {
            req.setName(pos.getName() + "-" + shift.getName());
        }
        if (!StringUtils.hasText(req.getStartTime())) {
            req.setStartTime(shift.getStartTime());
        }
        if (!StringUtils.hasText(req.getEndTime())) {
            req.setEndTime(shift.getEndTime());
        }
    }

    private void apply(SchCoverageDemand d, SchCoverageDemand req) {
        d.setName(req.getName().trim());
        d.setPositionId(req.getPositionId());
        d.setShiftTemplateId(req.getShiftTemplateId());
        d.setStartTime(req.getStartTime());
        d.setEndTime(req.getEndTime());
        d.setMinCount(req.getMinCount());
        d.setMaxCount(req.getMaxCount());
        d.setPriority(req.getPriority());
        d.setAllowOverstaff(req.getAllowOverstaff());
        d.setTemplateType(req.getTemplateType());
        d.setWeekdays(req.getWeekdays());
        d.setDateFrom(req.getDateFrom());
        d.setDateTo(req.getDateTo());
        d.setActive(req.getActive());
        d.setRemark(req.getRemark());
    }

    // ---------------------------------------------------------------- 展开

    /** 日期类型：HOLIDAY / WEEKEND / WORKDAY（调休上班日按 WORKDAY） */
    public String dayType(LocalDate date, Map<LocalDate, String> holidayMap) {
        String h = holidayMap.get(date);
        if (h != null) {
            return "WORKDAY".equals(h) ? "WORKDAY" : "HOLIDAY";
        }
        return SchConstants.isWeekend(date) ? "WEEKEND" : "WORKDAY";
    }

    /**
     * 把覆盖需求展开成具体日期的需求项，同一（日期×岗位×班次）合并。
     *
     * @param from        开始日期
     * @param to          结束日期
     * @param positionIds 只展开这些岗位（空=全部参与排班的岗位）
     */
    public List<Expanded> expand(LocalDate from, LocalDate to, Collection<Long> positionIds) {
        if (from == null || to == null || to.isBefore(from)) {
            throw BizException.param("日期范围不合法");
        }
        Map<Long, SchPosition> positions = new HashMap<>();
        for (SchPosition p : positionMapper.selectList(null)) {
            if (p.getSchedulable() != null && p.getSchedulable() == 1 && p.getActive() != null && p.getActive() == 1) {
                positions.put(p.getId(), p);
            }
        }
        Map<Long, SchShiftTemplate> shifts = new HashMap<>();
        for (SchShiftTemplate s : shiftMapper.selectList(null)) {
            shifts.put(s.getId(), s);
        }
        Map<LocalDate, String> holidayMap = new HashMap<>();
        for (SchHolidayMapperAccess.Holiday h : loadHolidays(from, to)) {
            holidayMap.put(h.date(), h.type());
        }
        Set<Long> filter = positionIds == null || positionIds.isEmpty() ? null : new java.util.HashSet<>(positionIds);
        Map<String, Expanded> merged = new LinkedHashMap<>();
        List<SchCoverageDemand> demands = mapper.selectList(new LambdaQueryWrapper<SchCoverageDemand>()
                .eq(SchCoverageDemand::getActive, 1));
        for (SchCoverageDemand d : demands) {
            if (!positions.containsKey(d.getPositionId())) {
                continue;
            }
            if (filter != null && !filter.contains(d.getPositionId())) {
                continue;
            }
            SchShiftTemplate s = shifts.get(d.getShiftTemplateId());
            if (s == null || (s.getActive() != null && s.getActive() != 1)) {
                continue;
            }
            LocalDate start = d.getDateFrom().isAfter(from) ? d.getDateFrom() : from;
            LocalDate end = d.getDateTo() != null && d.getDateTo().isBefore(to) ? d.getDateTo() : to;
            if (end.isBefore(start)) {
                continue;
            }
            List<Integer> customDays = "CUSTOM".equals(d.getTemplateType())
                    ? SchConstants.parseWeekdays(d.getWeekdays()) : List.of();
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                if (!matches(d.getTemplateType(), date, customDays, holidayMap)) {
                    continue;
                }
                String key = date + "|" + d.getPositionId() + "|" + d.getShiftTemplateId();
                Expanded e = merged.get(key);
                int min = d.getMinCount() == null ? 0 : d.getMinCount();
                int max = d.getMaxCount() == null ? 0 : d.getMaxCount();
                int priority = d.getPriority() == null ? 0 : d.getPriority();
                if (e == null) {
                    e = new Expanded();
                    e.setDate(date);
                    e.setPositionId(d.getPositionId());
                    e.setShiftId(d.getShiftTemplateId());
                    e.setMinCount(min);
                    e.setMaxCount(max);
                    e.setPriority(priority);
                    e.setAllowOverstaff(d.getAllowOverstaff() != null && d.getAllowOverstaff() == 1);
                    merged.put(key, e);
                } else {
                    e.setMinCount(Math.max(e.getMinCount(), min));
                    e.setMaxCount(mergeMax(e.getMaxCount(), max));
                    e.setPriority(Math.max(e.getPriority(), priority));
                    e.setAllowOverstaff(e.isAllowOverstaff() || (d.getAllowOverstaff() != null && d.getAllowOverstaff() == 1));
                }
            }
        }
        List<Expanded> list = new ArrayList<>(merged.values());
        list.sort(Comparator.comparing(Expanded::getDate).thenComparing(Expanded::getPositionId)
                .thenComparing(Expanded::getShiftId));
        return list;
    }

    private int mergeMax(int a, int b) {
        if (a == 0) {
            return b;
        }
        if (b == 0) {
            return a;
        }
        return Math.max(a, b);
    }

    public List<SolveInput.CoverageIn> toEngine(List<Expanded> expanded) {
        List<SolveInput.CoverageIn> out = new ArrayList<>();
        for (Expanded e : expanded) {
            SolveInput.CoverageIn c = new SolveInput.CoverageIn();
            c.setDate(e.getDate());
            c.setPositionId(e.getPositionId());
            c.setShiftId(e.getShiftId());
            c.setMinCount(e.getMinCount());
            c.setMaxCount(e.getMaxCount());
            c.setPriority(e.getPriority());
            c.setAllowOverstaff(e.isAllowOverstaff());
            out.add(c);
        }
        return out;
    }

    private boolean matches(String type, LocalDate date, List<Integer> customDays, Map<LocalDate, String> holidayMap) {
        String dt = dayType(date, holidayMap);
        if (type == null) {
            return true;
        }
        return switch (type) {
            case "DAILY" -> true;
            case "WORKDAY" -> "WORKDAY".equals(dt);
            case "WEEKEND" -> "WEEKEND".equals(dt);
            case "HOLIDAY" -> "HOLIDAY".equals(dt);
            case "CUSTOM" -> customDays.contains(date.getDayOfWeek().getValue());
            default -> false;
        };
    }

    public List<SchHolidayMapperAccess.Holiday> loadHolidays(LocalDate from, LocalDate to) {
        List<SchHolidayMapperAccess.Holiday> list = new ArrayList<>();
        for (var h : holidayMapper.selectList(new LambdaQueryWrapper<com.company.pm.schedule.entity.SchHoliday>()
                .ge(com.company.pm.schedule.entity.SchHoliday::getHolidayDate, from.minusDays(1))
                .le(com.company.pm.schedule.entity.SchHoliday::getHolidayDate, to.plusDays(1)))) {
            list.add(new SchHolidayMapperAccess.Holiday(h.getHolidayDate(),
                    h.getHolidayType() == null ? "HOLIDAY" : h.getHolidayType(), h.getName()));
        }
        return list;
    }

    /** 节假日最小载体：避免外部直接依赖实体/租户字段 */
    public static final class SchHolidayMapperAccess {
        private SchHolidayMapperAccess() {
        }

        public record Holiday(LocalDate date, String type, String name) {
        }
    }

    @Data
    public static class Expanded {
        private LocalDate date;
        private Long positionId;
        private Long shiftId;
        private int minCount;
        private int maxCount;
        private int priority;
        private boolean allowOverstaff;
    }
}

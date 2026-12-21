package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.RuleTestRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.engine.EffectiveRule;
import com.company.pm.schedule.engine.ScheduleRuleChecker;
import com.company.pm.schedule.engine.SolveInput;
import com.company.pm.schedule.entity.SchHoliday;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.mapper.SchHolidayMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 规则测试器：选人员 + 日期范围，预览每天各班的可用性与命中原因。 */
@Service
public class SchRuleTestService {

    private final ScheduleContextService contextService;
    private final SchPersonMapper personMapper;
    private final SchPositionMapper positionMapper;
    private final SchHolidayMapper holidayMapper;
    private final SchShiftTemplateMapper shiftMapper;

    public SchRuleTestService(ScheduleContextService contextService, SchPersonMapper personMapper,
                              SchPositionMapper positionMapper, SchHolidayMapper holidayMapper,
                              SchShiftTemplateMapper shiftMapper) {
        this.contextService = contextService;
        this.personMapper = personMapper;
        this.positionMapper = positionMapper;
        this.holidayMapper = holidayMapper;
        this.shiftMapper = shiftMapper;
    }

    public SchVos.RuleTestResultVo test(RuleTestRequest req) {
        if (req == null || req.getPersonId() == null) {
            throw BizException.param("请选择人员");
        }
        SchPerson person = personMapper.selectById(req.getPersonId());
        if (person == null) {
            throw BizException.notFound("人员不存在或已删除");
        }
        Long posId = req.getPositionId() != null ? req.getPositionId() : person.getPrimaryPositionId();
        if (posId == null) {
            throw BizException.param("该人员未设置主岗");
        }
        SchPosition pos = positionMapper.selectById(posId);
        if (pos == null) {
            throw BizException.param("岗位不存在");
        }
        LocalDate from = req.getDateFrom() == null ? LocalDate.now() : req.getDateFrom();
        LocalDate to = req.getDateTo() == null ? from.plusDays(6) : req.getDateTo();
        if (to.isBefore(from)) {
            throw BizException.param("结束日期不能早于开始日期");
        }
        if (from.plusDays(61).isBefore(to)) {
            throw BizException.param("规则测试一次最多 62 天");
        }
        SchVos.RuleTestResultVo vo = new SchVos.RuleTestResultVo();
        vo.setPersonId(person.getId());
        vo.setPersonName(person.getName());
        vo.setPositionName(pos.getName());
        vo.setDateFrom(from);
        vo.setDateTo(to);

        SchRuleResolver.Resolved resolved = contextService.resolveFor(person.getId(), posId);
        if (resolved != null) {
            vo.setEffectiveRule(toRuleVo(resolved.rule));
            vo.setRuleSources(resolved.sources);
        }

        SolveInput ctx = contextService.buildContext(from, to, null, null);
        ScheduleRuleChecker checker = new ScheduleRuleChecker(ctx);
        SolveInput.PersonIn personIn = null;
        for (SolveInput.PersonIn p : ctx.getPersons()) {
            if (Objects.equals(p.getId(), person.getId())) {
                personIn = p;
                break;
            }
        }
        SolveInput.PositionIn posIn = checker.position(posId);

        Map<LocalDate, String> holidayNames = new HashMap<>();
        for (SchHoliday h : holidayMapper.selectList(new LambdaQueryWrapper<SchHoliday>()
                .ge(SchHoliday::getHolidayDate, from).le(SchHoliday::getHolidayDate, to))) {
            holidayNames.put(h.getHolidayDate(), h.getName());
        }
        Map<Long, Boolean> activeMap = new HashMap<>();
        for (SchShiftTemplate s : shiftMapper.selectList(null)) {
            activeMap.put(s.getId(), s.getActive() == null || s.getActive() == 1);
        }
        List<SolveInput.ShiftIn> activeShifts = new ArrayList<>();
        for (SolveInput.ShiftIn s : ctx.getShifts()) {
            if (Boolean.TRUE.equals(activeMap.get(s.getId()))) {
                activeShifts.add(s);
            }
        }

        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            SchVos.RuleTestDailyVo day = new SchVos.RuleTestDailyVo();
            day.setDate(d);
            int wd = d.getDayOfWeek().getValue();
            day.setWeekday(wd);
            day.setWeekdayLabel(SchConstants.weekdayCn(wd));
            String dt = ctx.dayType(d);
            day.setWeekend("WEEKEND".equals(dt));
            day.setHoliday("HOLIDAY".equals(dt));
            day.setHolidayName(holidayNames.get(d));
            boolean anyLeave = false;
            StringBuilder leaveText = new StringBuilder();
            for (SolveInput.LeaveIn lv : ctx.getLeaves()) {
                if (Objects.equals(lv.getPersonId(), person.getId())
                        && !d.isBefore(lv.getStartDate()) && !d.isAfter(lv.getEndDate())) {
                    anyLeave = true;
                    if (leaveText.length() > 0) {
                        leaveText.append("、");
                    }
                    leaveText.append(lv.getStartTime() == null || lv.getStartTime().isBlank()
                            ? "全天" : lv.getStartTime() + "-" + lv.getEndTime());
                }
            }
            day.setOnLeave(anyLeave);
            day.setLeaveText(leaveText.length() == 0 ? null : leaveText.toString());
            for (SolveInput.ShiftIn sh : activeShifts) {
                SchVos.ShiftAvailVo av = new SchVos.ShiftAvailVo();
                av.setShiftId(sh.getId());
                av.setShiftName(sh.getName());
                av.setTimeLabel(shiftTimeLabel(sh));
                if (personIn == null || posIn == null) {
                    av.setAvailable(false);
                    av.getReasons().add(personIn == null ? "人员已停用/不在排班范围" : "岗位不存在或已停用");
                } else {
                    List<ScheduleRuleChecker.Violation> vs = checker.check(personIn, posIn, sh, d, List.of());
                    boolean hard = ScheduleRuleChecker.hasHard(vs);
                    av.setAvailable(!hard);
                    for (ScheduleRuleChecker.Violation v : vs) {
                        if (v.isHard()) {
                            av.getReasons().add(v.getLabel() + "：" + v.getMessage());
                        } else {
                            av.getSoftHints().add(v.getLabel() + "：" + v.getMessage());
                        }
                    }
                }
                day.getShifts().add(av);
            }
            vo.getDays().add(day);
        }
        return vo;
    }

    private String shiftTimeLabel(SolveInput.ShiftIn sh) {
        String text = sh.getStartTime() + "-" + sh.getEndTime();
        if (sh.isCrossDay()) {
            text += "（次日）";
        }
        return text;
    }

    private SchVos.RuleVo toRuleVo(EffectiveRule r) {
        SchVos.RuleVo vo = new SchVos.RuleVo();
        vo.setMaxShiftsPerDay(r.getMaxShiftsPerDay());
        vo.setMaxWeeklyHours(r.getMaxWeeklyHours());
        vo.setMaxWeeklyDays(r.getMaxWeeklyDays());
        vo.setMaxContinuousDays(r.getMaxContinuousDays());
        vo.setMinRestHours(r.getMinRestHours());
        vo.setNightRest(r.getNightRest());
        vo.setMaxNightStreak(r.getMaxNightStreak());
        vo.setHolidayWorkAllowed(r.getHolidayWorkAllowed());
        vo.setFixedRestWeekdays(r.getFixedRestWeekdays());
        vo.setAllowSwap(r.getAllowSwap());
        vo.setAllowConsecutive(r.getAllowConsecutive());
        vo.setHardCodes(String.join(",", r.getHardCodes()));
        vo.setHardCodeList(new ArrayList<>(r.getHardCodes()));
        return vo;
    }
}

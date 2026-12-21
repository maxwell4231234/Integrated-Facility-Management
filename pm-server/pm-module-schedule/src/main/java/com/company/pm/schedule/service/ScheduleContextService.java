package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.engine.EffectiveRule;
import com.company.pm.schedule.engine.SolveInput;
import com.company.pm.schedule.entity.SchLeaveRequest;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPersonPosition;
import com.company.pm.schedule.entity.SchPersonQual;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchRestRule;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.mapper.SchLeaveRequestMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPersonPositionMapper;
import com.company.pm.schedule.mapper.SchPersonQualMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchRestRuleMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 求解/校验上下文构建：把数据库当前配置装载成与引擎解耦的 {@link SolveInput}。
 * 求解、发布校验、调班校验、规则测试器都走这里，保证硬软约束口径一致。
 */
@Service
public class ScheduleContextService {

    private final SchPositionMapper positionMapper;
    private final SchPersonMapper personMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchPersonPositionMapper personPositionMapper;
    private final SchPersonQualMapper personQualMapper;
    private final SchRestRuleMapper ruleMapper;
    private final SchLeaveRequestMapper leaveMapper;
    private final SchCoverageService coverageService;
    private final SchRuleResolver ruleResolver;
    private final SchConfigService configService;

    public ScheduleContextService(SchPositionMapper positionMapper, SchPersonMapper personMapper,
                                  SchShiftTemplateMapper shiftMapper, SchPersonPositionMapper personPositionMapper,
                                  SchPersonQualMapper personQualMapper, SchRestRuleMapper ruleMapper,
                                  SchLeaveRequestMapper leaveMapper, SchCoverageService coverageService,
                                  SchRuleResolver ruleResolver, SchConfigService configService) {
        this.positionMapper = positionMapper;
        this.personMapper = personMapper;
        this.shiftMapper = shiftMapper;
        this.personPositionMapper = personPositionMapper;
        this.personQualMapper = personQualMapper;
        this.ruleMapper = ruleMapper;
        this.leaveMapper = leaveMapper;
        this.coverageService = coverageService;
        this.ruleResolver = ruleResolver;
        this.configService = configService;
    }

    /**
     * @param from        开始日期
     * @param to          结束日期
     * @param positionIds 只排这些岗位（空=全部）
     * @param teamIds     只排这些班组（空=全部）
     */
    public SolveInput buildContext(LocalDate from, LocalDate to, List<Long> positionIds, List<Long> teamIds) {
        SolveInput in = new SolveInput();
        in.setDateFrom(from);
        in.setDateTo(to);
        in.setSeed(configService.getLong(SchConstants.CFG_SEED, SchConstants.DEFAULT_SEED));
        in.setTimeLimitSeconds(configService.getInt(SchConstants.CFG_TIME_LIMIT, SchConstants.DEFAULT_TIME_LIMIT_SECONDS));
        in.setWeightFairness(configService.getInt(SchConstants.CFG_SOFT_FAIRNESS, SchConstants.DEFAULT_SOFT_FAIRNESS));
        in.setWeightPreference(configService.getInt(SchConstants.CFG_SOFT_PREFERENCE, SchConstants.DEFAULT_SOFT_PREFERENCE));
        in.setWeightContinuity(configService.getInt(SchConstants.CFG_SOFT_CONTINUITY, SchConstants.DEFAULT_SOFT_CONTINUITY));
        in.setWeightOvertime(configService.getInt(SchConstants.CFG_SOFT_OVERTIME, SchConstants.DEFAULT_SOFT_OVERTIME));
        in.setWeightNightRest(configService.getInt(SchConstants.CFG_SOFT_NIGHT_REST, SchConstants.DEFAULT_SOFT_NIGHT_REST));

        Set<Long> posFilter = positionIds == null || positionIds.isEmpty() ? null : new HashSet<>(positionIds);
        Set<Long> teamFilter = teamIds == null || teamIds.isEmpty() ? null : new HashSet<>(teamIds);

        // ---- 岗位 ----
        List<SchPosition> positions = positionMapper.selectList(new LambdaQueryWrapper<SchPosition>()
                .orderByAsc(SchPosition::getSortNo).orderByAsc(SchPosition::getId));
        Map<Long, SchPosition> posMap = new HashMap<>();
        Set<Long> schedulablePosIds = new HashSet<>();
        for (SchPosition p : positions) {
            posMap.put(p.getId(), p);
            if (posFilter != null && !posFilter.contains(p.getId())) {
                continue;
            }
            if (teamFilter != null && (p.getTeamId() == null || !teamFilter.contains(p.getTeamId()))) {
                continue;
            }
            SolveInput.PositionIn pin = new SolveInput.PositionIn();
            pin.setId(p.getId());
            pin.setName(p.getName());
            pin.setRequireCert(p.getRequireCert() != null && p.getRequireCert() == 1);
            pin.setQualificationId(p.getQualificationId());
            pin.setAllowMultiPosition(p.getAllowMultiPosition() == null || p.getAllowMultiPosition() == 1);
            pin.setMaxNightStreak(p.getMaxNightStreak() == null ? 3 : p.getMaxNightStreak());
            pin.setMinRestHours(p.getMinRestHours() == null ? 11 : p.getMinRestHours());
            in.getPositions().add(pin);
            if (p.getSchedulable() != null && p.getSchedulable() == 1 && (p.getActive() == null || p.getActive() == 1)) {
                schedulablePosIds.add(p.getId());
            }
        }

        // ---- 人员 ----
        List<SchPerson> persons = personMapper.selectList(new LambdaQueryWrapper<SchPerson>()
                .eq(SchPerson::getActive, 1)
                .orderByAsc(SchPerson::getSortNo).orderByAsc(SchPerson::getId));
        Map<Long, List<Long>> personPositions = new HashMap<>();
        for (SchPersonPosition pp : personPositionMapper.selectList(null)) {
            personPositions.computeIfAbsent(pp.getPersonId(), k -> new ArrayList<>()).add(pp.getPositionId());
        }
        Map<Long, Map<Long, LocalDate>> qualMap = new HashMap<>();
        for (SchPersonQual q : personQualMapper.selectList(null)) {
            if ("REVOKED".equals(q.getStatus())) {
                continue;
            }
            Map<Long, LocalDate> m = qualMap.computeIfAbsent(q.getPersonId(), k -> new HashMap<>());
            Long qid = q.getQualificationId();
            LocalDate toDate = q.getValidTo();
            if (!m.containsKey(qid)) {
                m.put(qid, toDate);
            } else {
                LocalDate old = m.get(qid);
                if (old != null) {
                    if (toDate == null) {
                        m.put(qid, null);
                    } else if (toDate.isAfter(old)) {
                        m.put(qid, toDate);
                    }
                }
            }
        }

        // ---- 规则：先把所有规则按作用域建索引，再给每个人×岗位解析 ----
        List<SchRestRule> ruleList = ruleMapper.selectList(null);
        Map<String, SchRestRule> ruleIndex = ruleResolver.index(ruleList);

        for (SchPerson p : persons) {
            if (teamFilter != null && (p.getTeamId() == null || !teamFilter.contains(p.getTeamId()))) {
                continue;
            }
            SolveInput.PersonIn pin = new SolveInput.PersonIn();
            pin.setId(p.getId());
            pin.setName(p.getName());
            pin.setEmploymentStatus(p.getEmploymentStatus() == null ? "ACTIVE" : p.getEmploymentStatus());
            pin.setPrimaryPositionId(p.getPrimaryPositionId());
            Set<Long> held = new HashSet<>(personPositions.getOrDefault(p.getId(), List.of()));
            if (p.getPrimaryPositionId() != null) {
                held.add(p.getPrimaryPositionId());
            }
            pin.setPositionIds(held);
            pin.setTeamId(p.getTeamId());
            pin.setAllowNight(p.getAllowNight() == null || p.getAllowNight() == 1);
            pin.setPreferredShiftId(p.getPreferredShiftId());
            pin.setHolidayWork(p.getHolidayWork() == null || p.getHolidayWork() == 1);
            pin.setMaxWeeklyHours(p.getMaxWeeklyHours());
            pin.setMaxContinuousDays(p.getMaxContinuousDays());
            pin.setMinRestHours(p.getMinRestHours());
            pin.setQualValidTo(qualMap.getOrDefault(p.getId(), new HashMap<>()));
            in.getPersons().add(pin);

            for (Long posId : held) {
                SchPosition pos = posMap.get(posId);
                if (pos == null) {
                    continue;
                }
                EffectiveRule r = ruleResolver.resolveRule(p, pos, ruleIndex);
                in.getRules().put(p.getId() + ":" + posId, r);
            }
        }

        // ---- 班次模板 ----
        for (SchShiftTemplate s : shiftMapper.selectList(new LambdaQueryWrapper<SchShiftTemplate>()
                .orderByAsc(SchShiftTemplate::getSortNo).orderByAsc(SchShiftTemplate::getId))) {
            SolveInput.ShiftIn sh = toShiftIn(s);
            in.getShifts().add(sh);
        }

        // ---- 请假（已批准） ----
        LocalDate leaveFrom = from.minusDays(1);
        LocalDate leaveTo = to.plusDays(1);
        for (SchLeaveRequest lv : leaveMapper.selectList(new LambdaQueryWrapper<SchLeaveRequest>()
                .eq(SchLeaveRequest::getStatus, "APPROVED")
                .le(SchLeaveRequest::getStartDate, leaveTo)
                .ge(SchLeaveRequest::getEndDate, leaveFrom))) {
            SolveInput.LeaveIn l = new SolveInput.LeaveIn();
            l.setPersonId(lv.getPersonId());
            l.setStartDate(lv.getStartDate());
            l.setEndDate(lv.getEndDate());
            l.setStartTime(lv.getStartTime());
            l.setEndTime(lv.getEndTime());
            in.getLeaves().add(l);
        }

        // ---- 日历（前后各扩 14 天，供跨日休息/连续上班判断） ----
        Map<LocalDate, String> holidays = new HashMap<>();
        for (var h : coverageService.loadHolidays(from.minusDays(14), to.plusDays(14))) {
            holidays.put(h.date(), h.type());
        }
        for (LocalDate d = from.minusDays(14); !d.isAfter(to.plusDays(14)); d = d.plusDays(1)) {
            in.getDayTypes().put(d, coverageService.dayType(d, holidays));
        }

        // ---- 覆盖需求 ----
        List<SchCoverageService.Expanded> expanded = coverageService.expand(from, to, schedulablePosIds);
        in.setCoverages(coverageService.toEngine(expanded));
        return in;
    }

    public SolveInput.ShiftIn toShiftIn(SchShiftTemplate s) {
        SolveInput.ShiftIn sh = new SolveInput.ShiftIn();
        sh.setId(s.getId());
        sh.setName(s.getName());
        sh.setShortName(s.getShortName());
        sh.setColor(s.getColor());
        sh.setStartTime(s.getStartTime());
        sh.setEndTime(s.getEndTime());
        sh.setNight(s.getNight() != null && s.getNight() == 1);
        sh.setCrossDay(s.getCrossDay() != null && s.getCrossDay() == 1);
        List<int[]> intervals = parseIntervals(s);
        sh.setSegments(intervals);
        int total = 0;
        for (int[] seg : intervals) {
            total += Math.max(0, seg[1] - seg[0]);
        }
        double hours = s.getDurationHours() == null ? 0 : s.getDurationHours().doubleValue();
        if (hours <= 0) {
            hours = total / 60.0;
        }
        sh.setDurationHours(hours);
        return sh;
    }

    public List<int[]> parseIntervals(SchShiftTemplate s) {
        List<int[]> list = new ArrayList<>();
        if (s.getSegments() != null && !s.getSegments().isBlank()) {
            for (String part : s.getSegments().split("[,，;；]+")) {
                if (part.isBlank()) {
                    continue;
                }
                String[] se = part.trim().split("[-~—–]", 2);
                if (se.length != 2) {
                    continue;
                }
                int a = SchConstants.parseMinutes(se[0].trim());
                int b = SchConstants.parseMinutes(se[1].trim());
                if (a < 0 || b < 0) {
                    continue;
                }
                if (b <= a) {
                    b += 1440;
                }
                list.add(new int[]{a, b});
            }
        } else {
            int a = SchConstants.parseMinutes(s.getStartTime());
            int b = SchConstants.parseMinutes(s.getEndTime());
            if (a < 0) {
                a = 0;
            }
            if (b < 0) {
                b = a + 480;
            }
            if (b <= a) {
                b += 1440;
            }
            list.add(new int[]{a, b});
        }
        return list;
    }

    public static double hoursOf(SchShiftTemplate s) {
        if (s.getDurationHours() != null && s.getDurationHours().compareTo(BigDecimal.ZERO) > 0) {
            return s.getDurationHours().doubleValue();
        }
        return 8;
    }

    /** 取某人某岗位的生效规则（对外给规则测试器/人员档案展示用） */
    public SchRuleResolver.Resolved resolveFor(Long personId, Long positionId) {
        SchPerson p = personMapper.selectById(personId);
        SchPosition pos = positionMapper.selectById(positionId);
        if (p == null) {
            return null;
        }
        if (pos == null) {
            pos = positionId == null ? null : positionMapper.selectById(positionId);
        }
        if (pos == null && p.getPrimaryPositionId() != null) {
            pos = positionMapper.selectById(p.getPrimaryPositionId());
        }
        if (pos == null) {
            return null;
        }
        Map<String, SchRestRule> idx = ruleResolver.index(ruleMapper.selectList(null));
        return ruleResolver.resolve(p, pos, idx);
    }
}

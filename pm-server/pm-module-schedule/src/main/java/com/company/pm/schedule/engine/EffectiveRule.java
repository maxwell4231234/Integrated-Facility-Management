package com.company.pm.schedule.engine;

import lombok.Data;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 某人在某岗位下最终生效的工作休息规则（已按 人员&gt;岗位&gt;班组&gt;全局 逐字段合并）。
 * hardCodes 内是硬约束；不在其中的按软约束计入优化目标。
 */
@Data
public class EffectiveRule {

    private Integer maxShiftsPerDay = 1;
    private Integer maxWeeklyHours = 40;
    private Integer maxWeeklyDays = 6;
    private Integer maxContinuousDays = 6;
    private Integer minRestHours = 11;
    private Integer nightRest = 1;
    private Integer maxNightStreak = 3;
    private Integer holidayWorkAllowed = 1;
    private String fixedRestWeekdays = "";
    private Integer allowSwap = 1;
    private Integer allowConsecutive = 1;
    private Set<String> hardCodes = new HashSet<>(Arrays.asList(
            "maxShiftsPerDay", "maxWeeklyHours", "maxWeeklyDays", "maxContinuousDays",
            "minRestHours", "nightRest", "maxNightStreak", "holidayWork", "fixedRest", "leaveBlock"));

    public boolean hard(String code) {
        return hardCodes.contains(code);
    }

    /** 该约束是否标记为软约束（不在 hardCodes 里） */
    public boolean soft(String code) {
        return !hardCodes.contains(code);
    }

    public EffectiveRule copy() {
        EffectiveRule r = new EffectiveRule();
        r.setMaxShiftsPerDay(maxShiftsPerDay);
        r.setMaxWeeklyHours(maxWeeklyHours);
        r.setMaxWeeklyDays(maxWeeklyDays);
        r.setMaxContinuousDays(maxContinuousDays);
        r.setMinRestHours(minRestHours);
        r.setNightRest(nightRest);
        r.setMaxNightStreak(maxNightStreak);
        r.setHolidayWorkAllowed(holidayWorkAllowed);
        r.setFixedRestWeekdays(fixedRestWeekdays);
        r.setAllowSwap(allowSwap);
        r.setAllowConsecutive(allowConsecutive);
        r.setHardCodes(new HashSet<>(hardCodes));
        return r;
    }
}

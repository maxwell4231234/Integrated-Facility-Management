package com.company.pm.schedule.engine;

import com.company.pm.schedule.constant.SchConstants;
import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * 排班约束检查器：求解器、发布校验、手工调整、调班校验共用同一份硬/软约束口径。
 *
 * <p>硬约束（PRD 5.1）：同一时间段最多一班、岗位/资质匹配、请假/离职停用不可排、
 * 班次间最小休息、周工时/最大连续工作天数、锁定班次不可改（由调用方保证不修改锁定行）。
 * 其余规则项按规则里 hardCodes 决定硬/软：硬则阻止，软则进入求解打分/提示。
 */
public class ScheduleRuleChecker {

    private final SolveInput input;
    private final Map<Long, SolveInput.ShiftIn> shifts = new HashMap<>();
    private final Map<Long, SolveInput.PositionIn> positions = new HashMap<>();

    public ScheduleRuleChecker(SolveInput input) {
        this.input = input;
        for (SolveInput.ShiftIn s : input.getShifts()) {
            shifts.put(s.getId(), s);
        }
        for (SolveInput.PositionIn p : input.getPositions()) {
            positions.put(p.getId(), p);
        }
    }

    public SolveInput.ShiftIn shift(Long id) {
        return shifts.get(id);
    }

    public SolveInput.PositionIn position(Long id) {
        return positions.get(id);
    }

    public Occ occ(LocalDate date, SolveInput.ShiftIn shift, Long positionId, Long personId) {
        Occ o = new Occ();
        o.setDate(date);
        o.setShift(shift);
        o.setPositionId(positionId);
        o.setPersonId(personId);
        long base = date.toEpochDay() * 1440L;
        List<long[]> abs = new ArrayList<>();
        for (int[] seg : shift.intervals()) {
            abs.add(new long[]{base + seg[0], base + seg[1]});
        }
        o.setAbs(abs);
        return o;
    }

    /** 新建一条占用的同时把校验所需的字段摊平，避免调用方反复组装 */
    public Occ occ(SolveInput.FixedAssignment a) {
        SolveInput.ShiftIn s = shifts.get(a.getShiftId());
        if (s == null) {
            return null;
        }
        return occ(a.getDate(), s, a.getPositionId(), a.getPersonId());
    }

    /**
     * 检查把 person 在 date 排上 shift(岗位 pos) 是否可行。
     *
     * @param person 人员
     * @param pos    岗位
     * @param shift  班次模板
     * @param date   日期
     * @param occs   该人其余所有已占用记录（不含本次候选；锁定/历史/其他已生成）
     * @return 违反项（含硬/软标记），空表示全部通过
     */
    public List<Violation> check(SolveInput.PersonIn person, SolveInput.PositionIn pos,
                                 SolveInput.ShiftIn shift, LocalDate date, List<Occ> occs) {
        List<Violation> out = new ArrayList<>();
        if (person == null || pos == null || shift == null) {
            out.add(Violation.hard("PARAM", "排班参数", "人员/岗位/班次不存在"));
            return out;
        }
        // ---- 硬约束：人员状态 ----
        if (!person.active()) {
            String st = SchConstants.label(SchConstants.EMPLOYMENT_STATUS, person.getEmploymentStatus());
            out.add(Violation.hard("EMPLOYMENT", "人员状态", "人员当前状态为「" + st + "」，不可排班"));
            return out;
        }
        // ---- 岗位匹配 / 兼岗 ----
        boolean holds = person.getPositionIds() != null && person.getPositionIds().contains(pos.getId());
        boolean multiBlocked = !pos.isAllowMultiPosition()
                && !Objects.equals(person.getPrimaryPositionId(), pos.getId());
        if (!holds || multiBlocked) {
            out.add(Violation.hard("POSITION", "岗位匹配",
                    "人员不具备岗位「" + pos.getName() + "」资格" + (multiBlocked ? "（岗位不允许兼岗）" : "")));
        }
        // ---- 资质 ----
        if (pos.getQualificationId() != null && !person.hasValidQual(pos.getQualificationId(), date)) {
            out.add(Violation.hard("QUALIFICATION", "资质", "所需资质无效或已过期"));
        }
        // ---- 夜班意愿 ----
        if (shift.isNight() && !person.isAllowNight()) {
            out.add(Violation.hard("NIGHT_FORBIDDEN", "夜班限制", "人员不允许上夜班"));
        }
        // ---- 请假 ----
        for (SolveInput.LeaveIn lv : input.getLeaves()) {
            if (Objects.equals(lv.getPersonId(), person.getId()) && lv.covers(date, shift.intervals())) {
                out.add(Violation.hard("LEAVE", "请假", "已批准请假期间不可排班"));
                break;
            }
        }

        // ---- 候选占用与重叠 ----
        Occ cand = occ(date, shift, pos.getId(), person.getId());
        boolean overlap = false;
        for (Occ o : occs) {
            if (overlaps(cand.getAbs(), o.getAbs())) {
                overlap = true;
            }
        }
        if (overlap) {
            out.add(Violation.hard("OVERLAP", "时间重叠", "同一时间段已有班次"));
        }

        EffectiveRule r = input.ruleFor(person.getId(), pos.getId());
        if (r == null) {
            r = input.getDefaultRule();
        }

        // ---- 每日最多班次数 ----
        int maxPerDay = v(r.getMaxShiftsPerDay());
        if (maxPerDay > 0) {
            int sameDay = 0;
            for (Occ o : occs) {
                if (date.equals(o.getDate())) {
                    sameDay++;
                }
            }
            if (sameDay + 1 > maxPerDay) {
                out.add(Violation.of("maxShiftsPerDay", "每日最多班次", r.hard("maxShiftsPerDay"),
                        "当日已排 " + sameDay + " 班，超过上限 " + maxPerDay));
            }
        }

        // ---- 班次间最小休息 ----
        int minRest = v(r.getMinRestHours());
        if (minRest > 0 && !overlap) {
            long limit = minRest * 60L;
            long minGap = Long.MAX_VALUE;
            for (Occ o : occs) {
                long g = minGapMinutes(cand.getAbs(), o.getAbs());
                if (g >= 0 && g < minGap) {
                    minGap = g;
                }
            }
            if (minGap != Long.MAX_VALUE && minGap < limit) {
                out.add(Violation.of("minRestHours", "最小休息间隔", r.hard("minRestHours"),
                        "与相邻班次间隔 " + fmtGap(minGap) + "，小于要求的 " + minRest + " 小时"));
            }
        }

        // ---- 最大连续工作天数（含前后已排日期连成的连续段） ----
        int maxCont = v(r.getMaxContinuousDays());
        if (maxCont > 0) {
            Set<LocalDate> workDays = new TreeSet<>();
            for (Occ o : occs) {
                workDays.add(o.getDate());
            }
            workDays.add(date);
            int run = 1;
            LocalDate d = date.minusDays(1);
            while (workDays.contains(d)) {
                run++;
                d = d.minusDays(1);
            }
            d = date.plusDays(1);
            while (workDays.contains(d)) {
                run++;
                d = d.plusDays(1);
            }
            if (run > maxCont) {
                out.add(Violation.of("maxContinuousDays", "最大连续工作天数", r.hard("maxContinuousDays"),
                        "连续工作将达 " + run + " 天，超过上限 " + maxCont + " 天"));
            }
        }

        // ---- 周工时 / 周工作天数（ISO 周：周一至周日） ----
        int weekKey = SolveInput.isoWeekKey(date);
        int maxWeeklyHours = v(r.getMaxWeeklyHours());
        int maxWeeklyDays = v(r.getMaxWeeklyDays());
        if (maxWeeklyHours > 0 || maxWeeklyDays > 0) {
            double weekHours = shiftHours(shift);
            Set<LocalDate> weekDates = new TreeSet<>();
            weekDates.add(date);
            for (Occ o : occs) {
                if (SolveInput.isoWeekKey(o.getDate()) == weekKey) {
                    weekHours += shiftHours(o.getShift());
                    weekDates.add(o.getDate());
                }
            }
            if (maxWeeklyHours > 0 && weekHours > maxWeeklyHours + 1e-6) {
                out.add(Violation.of("maxWeeklyHours", "每周最大工时", r.hard("maxWeeklyHours"),
                        "本周工时将达 " + trim(weekHours) + " 小时，超过上限 " + maxWeeklyHours + " 小时"));
            }
            if (maxWeeklyDays > 0 && weekDates.size() > maxWeeklyDays) {
                out.add(Violation.of("maxWeeklyDays", "每周最大工作天数", r.hard("maxWeeklyDays"),
                        "本周工作将达 " + weekDates.size() + " 天，超过上限 " + maxWeeklyDays + " 天"));
            }
        }

        // ---- 夜班后强制休息 ----
        if (r.getNightRest() != null && r.getNightRest() == 1) {
            boolean prevNight = false;
            for (Occ o : occs) {
                if (o.getShift().isNight() && date.minusDays(1).equals(o.getDate())) {
                    prevNight = true;
                    break;
                }
            }
            if (prevNight) {
                out.add(Violation.of("nightRest", "夜班后休息", r.hard("nightRest"), "前一日为夜班，当日需强制休息"));
            }
        }

        // ---- 连续夜班上限 ----
        int maxNightStreak = v(r.getMaxNightStreak());
        if (shift.isNight() && maxNightStreak > 0) {
            Set<LocalDate> nightDates = new TreeSet<>();
            for (Occ o : occs) {
                if (o.getShift().isNight()) {
                    nightDates.add(o.getDate());
                }
            }
            int streak = 1;
            LocalDate d = date.minusDays(1);
            while (nightDates.contains(d)) {
                streak++;
                d = d.minusDays(1);
            }
            if (streak > maxNightStreak) {
                out.add(Violation.of("maxNightStreak", "连续夜班上限", r.hard("maxNightStreak"),
                        "连续夜班将达 " + streak + " 天，超过上限 " + maxNightStreak + " 天"));
            }
        }

        // ---- 固定休息星期 ----
        if (r.getFixedRestWeekdays() != null && !r.getFixedRestWeekdays().isBlank()) {
            List<Integer> rest = SchConstants.parseWeekdays(r.getFixedRestWeekdays());
            if (rest.contains(date.getDayOfWeek().getValue())) {
                out.add(Violation.of("fixedRest", "固定休息日", r.hard("fixedRest"),
                        SchConstants.weekdayCn(date.getDayOfWeek().getValue()) + "为固定休息日"));
            }
        }

        // ---- 节假日/周末可排 ----
        String dayType = input.dayType(date);
        if (!"WORKDAY".equals(dayType) && r.getHolidayWorkAllowed() != null && r.getHolidayWorkAllowed() == 0) {
            out.add(Violation.of("holidayWork", "节假日/周末可排", r.hard("holidayWork"),
                    ("HOLIDAY".equals(dayType) ? "节假日" : "周末") + "不可排班"));
        }
        return out;
    }

    // ---------------------------------------------------------------- 工具

    private static int v(Integer n) {
        return n == null ? 0 : n;
    }

    private static double shiftHours(SolveInput.ShiftIn s) {
        double h = s.getDurationHours();
        if (h > 0) {
            return h;
        }
        int minutes = 0;
        for (int[] seg : s.intervals()) {
            minutes += Math.max(0, seg[1] - seg[0]);
        }
        return minutes / 60.0;
    }

    private static boolean overlaps(List<long[]> a, List<long[]> b) {
        for (long[] x : a) {
            for (long[] y : b) {
                if (x[0] < y[1] && y[0] < x[1]) {
                    return true;
                }
            }
        }
        return false;
    }

    private static long minGapMinutes(List<long[]> a, List<long[]> b) {
        long min = Long.MAX_VALUE;
        for (long[] x : a) {
            for (long[] y : b) {
                long gap;
                if (x[1] <= y[0]) {
                    gap = y[0] - x[1];
                } else if (y[1] <= x[0]) {
                    gap = x[0] - y[1];
                } else {
                    gap = 0;
                }
                if (gap < min) {
                    min = gap;
                }
            }
        }
        return min;
    }

    private static String fmtGap(long minutes) {
        if (minutes < 60) {
            return minutes + " 分钟";
        }
        return trim(minutes / 60.0) + " 小时";
    }

    private static String trim(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.005) {
            return String.valueOf((long) Math.rint(v));
        }
        return String.format("%.1f", v);
    }

    public static boolean hasHard(List<Violation> list) {
        for (Violation v : list) {
            if (v.isHard()) {
                return true;
            }
        }
        return false;
    }

    public static List<Violation> hardOnly(List<Violation> list) {
        List<Violation> out = new ArrayList<>();
        for (Violation v : list) {
            if (v.isHard()) {
                out.add(v);
            }
        }
        return out;
    }

    public static List<Violation> softOnly(List<Violation> list) {
        List<Violation> out = new ArrayList<>();
        for (Violation v : list) {
            if (!v.isHard()) {
                out.add(v);
            }
        }
        return out;
    }

    /** 占用记录 */
    @Data
    public static class Occ {
        private LocalDate date;
        private SolveInput.ShiftIn shift;
        private Long positionId;
        private Long personId;
        private List<long[]> abs;
    }

    @Data
    public static class Violation {
        private String code;
        private String label;
        private boolean hard;
        private String message;

        public static Violation hard(String code, String label, String message) {
            return of(code, label, true, message);
        }

        public static Violation of(String code, String label, boolean hard, String message) {
            Violation v = new Violation();
            v.setCode(code);
            v.setLabel(label);
            v.setHard(hard);
            v.setMessage(message);
            return v;
        }
    }
}

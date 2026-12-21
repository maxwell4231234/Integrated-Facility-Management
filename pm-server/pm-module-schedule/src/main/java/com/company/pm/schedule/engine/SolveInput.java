package com.company.pm.schedule.engine;

import com.company.pm.schedule.constant.SchConstants;
import lombok.Data;

import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 求解器输入（与具体算法解耦，对应 PRD 6.2 的 JSON 契约）。
 */
@Data
public class SolveInput {

    private LocalDate dateFrom;
    private LocalDate dateTo;
    private int timeLimitSeconds = 30;
    private long seed = 20260101L;
    private String strategy = "BALANCE";

    private int weightFairness = 5;
    private int weightPreference = 3;
    private int weightContinuity = 2;
    private int weightOvertime = 2;
    private int weightNightRest = 2;

    private List<PositionIn> positions = new ArrayList<>();
    private List<PersonIn> persons = new ArrayList<>();
    private List<ShiftIn> shifts = new ArrayList<>();
    private List<CoverageIn> coverages = new ArrayList<>();
    private List<LeaveIn> leaves = new ArrayList<>();
    /** 保留的排班（锁定/增量保留/范围外不动）：既占用人，也抵扣覆盖需求 */
    private List<FixedAssignment> fixed = new ArrayList<>();
    /** 上下文排班（上月尾部等）：只参与休息/工时等规则检查，不抵扣覆盖需求 */
    private List<FixedAssignment> history = new ArrayList<>();
    /** 日期 → WORKDAY / WEEKEND / HOLIDAY */
    private Map<LocalDate, String> dayTypes = new HashMap<>();
    /** key = personId + ":" + positionId */
    private Map<String, EffectiveRule> rules = new HashMap<>();
    private EffectiveRule defaultRule = new EffectiveRule();

    public EffectiveRule ruleFor(Long personId, Long positionId) {
        EffectiveRule r = rules.get(personId + ":" + positionId);
        return r == null ? defaultRule : r;
    }

    public String dayType(LocalDate date) {
        String t = dayTypes.get(date);
        if (t != null) {
            return t;
        }
        return (date.getDayOfWeek().getValue() >= 6) ? "WEEKEND" : "WORKDAY";
    }

    @Data
    public static class PositionIn {
        private Long id;
        private String name;
        private boolean requireCert;
        private Long qualificationId;
        private boolean allowMultiPosition = true;
        private Integer maxNightStreak = 3;
        private Integer minRestHours = 11;
    }

    @Data
    public static class PersonIn {
        private Long id;
        private String name;
        private String employmentStatus = "ACTIVE";
        private Long primaryPositionId;
        private Set<Long> positionIds = new HashSet<>();
        private Long teamId;
        private boolean allowNight = true;
        private Long preferredShiftId;
        private boolean holidayWork = true;
        private Integer maxWeeklyHours;
        private Integer maxContinuousDays;
        private Integer minRestHours;
        /** 资质id → 有效期至（null=长期有效）。没持证就不在 map 里；吊销的不放进 map */
        private Map<Long, LocalDate> qualValidTo = new HashMap<>();

        public boolean active() {
            return "ACTIVE".equals(employmentStatus);
        }

        public boolean hasValidQual(Long qualificationId, LocalDate date) {
            if (qualificationId == null) {
                return true;
            }
            if (!qualValidTo.containsKey(qualificationId)) {
                return false;
            }
            LocalDate to = qualValidTo.get(qualificationId);
            return to == null || !to.isBefore(date);
        }
    }

    @Data
    public static class ShiftIn {
        private Long id;
        private String name;
        private String shortName;
        private String color;
        private String startTime;
        private String endTime;
        private boolean night;
        private boolean crossDay;
        private double durationHours = 8;
        /** 相对当天 00:00 的分钟区间 [start,end)，跨天 end 可 > 1440 */
        private List<int[]> segments = new ArrayList<>();

        public List<int[]> intervals() {
            if (segments != null && !segments.isEmpty()) {
                return segments;
            }
            List<int[]> list = new ArrayList<>();
            int s = SchConstants.parseMinutes(startTime);
            int e = SchConstants.parseMinutes(endTime);
            if (s < 0) {
                s = 0;
            }
            if (e < 0) {
                e = s + 480;
            }
            if (e <= s) {
                e += 1440;
            }
            list.add(new int[]{s, e});
            return list;
        }

        public int firstStart() {
            int m = Integer.MAX_VALUE;
            for (int[] seg : intervals()) {
                m = Math.min(m, seg[0]);
            }
            return m == Integer.MAX_VALUE ? 0 : m;
        }

        public int lastEnd() {
            int m = 0;
            for (int[] seg : intervals()) {
                m = Math.max(m, seg[1]);
            }
            return m;
        }
    }

    @Data
    public static class CoverageIn {
        private LocalDate date;
        private Long positionId;
        private Long shiftId;
        private Integer minCount = 1;
        private Integer maxCount = 0;
        private Integer priority = 1;
        private boolean allowOverstaff;
    }

    @Data
    public static class LeaveIn {
        private Long personId;
        private LocalDate startDate;
        private LocalDate endDate;
        private String startTime;
        private String endTime;

        public boolean covers(LocalDate date, List<int[]> candidateIntervals) {
            if (date.isBefore(startDate) || date.isAfter(endDate)) {
                return false;
            }
            int ls = SchConstants.parseMinutes(startTime);
            int le = SchConstants.parseMinutes(endTime);
            if (ls < 0 || le < 0) {
                return true;
            }
            if (le <= ls) {
                le += 1440;
            }
            for (int[] seg : candidateIntervals) {
                if (seg[0] < le && ls < seg[1]) {
                    return true;
                }
            }
            return false;
        }
    }

    @Data
    public static class FixedAssignment {
        private Long id;
        private LocalDate date;
        private Long positionId;
        private Long shiftId;
        private Long personId;
        private boolean locked;
        private String status;
        private String source;
    }

    /** 占用记录（求解过程中的内部结构也复用） */
    @Data
    public static class AssignmentOut {
        private LocalDate date;
        private Long positionId;
        private Long shiftId;
        private Long personId;
        private String startTime;
        private String endTime;
    }

    public static int isoWeekKey(LocalDate date) {
        WeekFields wf = WeekFields.ISO;
        return date.get(wf.weekBasedYear()) * 100 + date.get(wf.weekOfWeekBasedYear());
    }
}

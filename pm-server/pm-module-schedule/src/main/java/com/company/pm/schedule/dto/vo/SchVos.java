package com.company.pm.schedule.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 排班模块 V2 对外视图对象（集中放一处，避免 20 多个碎文件）。 */
public class SchVos {

    private SchVos() {
    }

    @Data
    public static class TeamVo {
        private Long id;
        private String name;
        private String teamType;
        private String teamTypeLabel;
        private Long leaderStaffId;
        private String leaderName;
        private Integer memberCount;
        private Integer sortNo;
        private Integer active;
        private String remark;
    }

    @Data
    public static class QualificationVo {
        private Long id;
        private String code;
        private String name;
        private Integer validMonths;
        private Integer active;
        private String remark;
        private Integer holderCount;
    }

    @Data
    public static class ShiftVo {
        private Long id;
        private String name;
        private String shortName;
        private String startTime;
        private String endTime;
        private Integer crossDay;
        private Integer night;
        private BigDecimal durationHours;
        private String segments;
        private String color;
        private Integer sortNo;
        private Integer active;
        private String remark;
        /** 展示用：08:00-16:00 或 08:00-12:00 / 13:00-17:00 */
        private String timeLabel;
    }

    @Data
    public static class PositionVo {
        private Long id;
        private String name;
        private Long teamId;
        private String teamName;
        private Integer headcount;
        private Integer schedulable;
        private Integer requireCert;
        private Long qualificationId;
        private String qualificationName;
        private Integer allowMultiPosition;
        private Integer maxNightStreak;
        private Integer minRestHours;
        private Integer sortNo;
        private Integer active;
        private String remark;
        private Integer personCount;
    }

    @Data
    public static class PersonQualVo {
        private Long id;
        private Long qualificationId;
        private String qualificationName;
        private String qualificationCode;
        private String certNo;
        private LocalDate validFrom;
        private LocalDate validTo;
        private String status;
        private Boolean expired;
        private Long daysToExpire;
        private String remark;
    }

    @Data
    public static class PersonVo {
        private Long id;
        private String name;
        private String staffNo;
        private String phone;
        private Long teamId;
        private String teamName;
        private Long primaryPositionId;
        private String primaryPositionName;
        private String employmentStatus;
        private String employmentStatusLabel;
        private LocalDate hireDate;
        private Integer allowNight;
        private Long preferredShiftId;
        private String preferredShiftName;
        private Integer holidayWork;
        private Integer maxWeeklyHours;
        private Integer maxContinuousDays;
        private Integer minRestHours;
        private Long userId;
        private String userName;
        private Integer sortNo;
        private Integer active;
        private String remark;
        private List<Long> positionIds = new ArrayList<>();
        private List<String> positionNames = new ArrayList<>();
        private List<PersonQualVo> quals = new ArrayList<>();
    }

    @Data
    public static class RuleVo {
        private Long id;
        private String scope;
        private String scopeLabel;
        private Long scopeId;
        private String scopeName;
        private Integer maxShiftsPerDay;
        private Integer maxWeeklyHours;
        private Integer maxWeeklyDays;
        private Integer maxContinuousDays;
        private Integer minRestHours;
        private Integer nightRest;
        private Integer maxNightStreak;
        private Integer holidayWorkAllowed;
        private String fixedRestWeekdays;
        private String fixedRestWeekdaysLabel;
        private Integer allowSwap;
        private Integer allowConsecutive;
        private String hardCodes;
        private List<String> hardCodeList = new ArrayList<>();
        private String remark;
    }

    @Data
    public static class RuleTestDailyVo {
        private LocalDate date;
        private Integer weekday;
        private String weekdayLabel;
        private Boolean weekend;
        private Boolean holiday;
        private String holidayName;
        private Boolean onLeave;
        private String leaveText;
        private List<ShiftAvailVo> shifts = new ArrayList<>();
    }

    @Data
    public static class ShiftAvailVo {
        private Long shiftId;
        private String shiftName;
        private String timeLabel;
        private Boolean available;
        private List<String> reasons = new ArrayList<>();
        /** 软约束提示（不阻止排班，但求解器会扣分） */
        private List<String> softHints = new ArrayList<>();
    }

    @Data
    public static class RuleTestResultVo {
        private Long personId;
        private String personName;
        private String positionName;
        private LocalDate dateFrom;
        private LocalDate dateTo;
        private RuleVo effectiveRule;
        private List<RuleTestDailyVo> days = new ArrayList<>();
        private Map<String, String> ruleSources = new LinkedHashMap<>();
    }

    @Data
    public static class DemandVo {
        private Long id;
        private String name;
        private Long positionId;
        private String positionName;
        private Long teamId;
        private String teamName;
        private Long shiftTemplateId;
        private String shiftName;
        private String shiftShortName;
        private String shiftColor;
        private String startTime;
        private String endTime;
        private String timeLabel;
        private Integer minCount;
        private Integer maxCount;
        private Integer priority;
        private Integer allowOverstaff;
        private String templateType;
        private String templateTypeLabel;
        private String weekdays;
        private LocalDate dateFrom;
        private LocalDate dateTo;
        private Integer active;
        private String remark;
    }

    @Data
    public static class LeaveVo {
        private Long id;
        private Long personId;
        private String personName;
        private String teamName;
        private String positionName;
        private String leaveType;
        private String leaveTypeLabel;
        private LocalDate startDate;
        private LocalDate endDate;
        private Integer days;
        private String startTime;
        private String endTime;
        private String reason;
        private String status;
        private String statusLabel;
        private Long approverId;
        private String approverName;
        private LocalDateTime approvedAt;
        private String approveRemark;
        private String attachment;
        private LocalDateTime createdAt;
        /** 审批通过后受影响的排班格数量 */
        private Integer conflictCount;
        private List<String> conflictTexts = new ArrayList<>();
    }

    @Data
    public static class ValidationCheck {
        private String code;
        private String label;
        private Boolean pass;
        private Boolean hard = true;
        private String message;

        public ValidationCheck() {
        }

        public ValidationCheck(String code, String label, boolean pass, boolean hard, String message) {
            this.code = code;
            this.label = label;
            this.pass = pass;
            this.hard = hard;
            this.message = message;
        }
    }

    @Data
    public static class SwapVo {
        private Long id;
        private Long requesterPersonId;
        private String requesterName;
        private Long originAssignmentId;
        private LocalDate originDate;
        private Long originShiftId;
        private String originShiftName;
        private String originPositionName;
        private Long targetPersonId;
        private String targetPersonName;
        private LocalDate targetDate;
        private Long targetShiftId;
        private String targetShiftName;
        private String swapType;
        private String swapTypeLabel;
        private String reason;
        private String status;
        private String statusLabel;
        private String validationJson;
        private List<ValidationCheck> checks = new ArrayList<>();
        private Boolean valid;
        private Long approverId;
        private String approverName;
        private LocalDateTime approvedAt;
        private String approveRemark;
        private Long planId;
        private Long resultPlanId;
        private LocalDateTime createdAt;
    }

    @Data
    public static class PlanVo {
        private Long id;
        private String name;
        private Integer year;
        private Integer month;
        private LocalDate dateFrom;
        private LocalDate dateTo;
        private Integer versionNo;
        private String status;
        private String statusLabel;
        private Long parentId;
        private String strategy;
        private String solveStatus;
        private Integer softScore;
        private String summary;
        private LocalDateTime generatedAt;
        private Long generatedBy;
        private String generatedByName;
        private LocalDateTime publishedAt;
        private Long publishedBy;
        private String publishedByName;
        private String remark;
        private Integer assignmentCount;
        private Integer gapCount;
        private Integer blockerCount;
    }

    @Data
    public static class CellVo {
        private Long id;
        private Long shiftId;
        private String shiftName;
        private String shortName;
        private String color;
        private Long positionId;
        private String positionName;
        private String timeLabel;
        private String status;
        private String statusLabel;
        private String source;
        private String sourceLabel;
        private Integer locked;
        private Integer confirmed;
        private String remark;
    }

    @Data
    public static class BoardDayVo {
        private LocalDate date;
        private Integer day;
        private String weekdayLabel;
        private Boolean weekend;
        private Boolean holiday;
        private String holidayName;
    }

    @Data
    public static class BoardRowVo {
        private Long personId;
        private String personName;
        private String staffNo;
        private Long teamId;
        private String teamName;
        private Long primaryPositionId;
        private String positionName;
        private String employmentStatus;
        private Integer workDays;
        private BigDecimal hours;
        private Integer nightDays;
        private Integer leaveDays;
        /** key = yyyy-MM-dd */
        private Map<String, CellVo> cells = new LinkedHashMap<>();
    }

    @Data
    public static class CoverageVo {
        private LocalDate date;
        private Long positionId;
        private String positionName;
        private Long shiftId;
        private String shiftName;
        private String shiftShortName;
        private String shiftColor;
        private String timeLabel;
        private Integer minCount;
        private Integer maxCount;
        private Integer got;
        private Integer gap;
        /** OK / SHORT / OVER */
        private String status;
    }

    @Data
    public static class BoardVo {
        private PlanVo plan;
        private Integer year;
        private Integer month;
        private List<BoardDayVo> days = new ArrayList<>();
        private List<ShiftVo> shifts = new ArrayList<>();
        private List<PositionVo> positions = new ArrayList<>();
        private List<TeamVo> teams = new ArrayList<>();
        private List<BoardRowVo> rows = new ArrayList<>();
        private List<CoverageVo> coverages = new ArrayList<>();
        private List<CoverageVo> gaps = new ArrayList<>();
        private Map<String, Object> stats = new LinkedHashMap<>();
    }

    @Data
    public static class ValidateResultVo {
        private Long planId;
        private Boolean passed;
        private List<ValidationCheck> blockers = new ArrayList<>();
        private List<ValidationCheck> warnings = new ArrayList<>();
        private String summary;
    }

    @Data
    public static class DiffItemVo {
        private LocalDate date;
        private Long personId;
        private String personName;
        private Long positionId;
        private String positionName;
        private String type;
        private String before;
        private String after;
    }

    @Data
    public static class DiffVo {
        private Long leftId;
        private String leftLabel;
        private Long rightId;
        private String rightLabel;
        private Integer added;
        private Integer removed;
        private Integer changed;
        private List<DiffItemVo> items = new ArrayList<>();
        private String summary;
    }

    @Data
    public static class ChangeImpactVo {
        private Long changeRequestId;
        private String changeType;
        private String changeTypeLabel;
        private String targetName;
        private LocalDate dateFrom;
        private LocalDate dateTo;
        private Integer affectedAssignments;
        private Integer affectedPlans;
        private Integer gapCount;
        private List<Map<String, Object>> affected = new ArrayList<>();
        private List<Map<String, Object>> gaps = new ArrayList<>();
        private List<String> suggestions = new ArrayList<>();
        private String summary;
    }

    @Data
    public static class ChangeVo {
        private Long id;
        private String changeType;
        private String changeTypeLabel;
        private String targetType;
        private Long targetId;
        private String targetName;
        private LocalDate dateFrom;
        private LocalDate dateTo;
        private String description;
        private String status;
        private String statusLabel;
        private String impactJson;
        private ChangeImpactVo impact;
        private Long resultPlanId;
        private Long handledBy;
        private String handledByName;
        private LocalDateTime handledAt;
        private String remark;
        private LocalDateTime createdAt;
    }

    @Data
    public static class NoticeVo {
        private Long id;
        private String receiverType;
        private Long receiverId;
        private String receiverName;
        private String kind;
        private String kindLabel;
        private String title;
        private String content;
        private String refType;
        private Long refId;
        private Integer readFlag;
        private LocalDateTime readAt;
        private LocalDateTime createdAt;
    }

    @Data
    public static class SelfProfileVo {
        private Boolean linked;
        private String userRealName;
        private String username;
        private PersonVo person;
        private RuleVo effectiveRule;
        private Integer unreadNotices;
        private String hint;
    }

    @Data
    public static class UnfilledVo {
        private LocalDate date;
        private Long positionId;
        private String positionName;
        private Long shiftId;
        private String shiftName;
        private String start;
        private String end;
        private Integer required;
        private Integer got;
        private Integer missing;
        private String reason;
    }

    @Data
    public static class SolveResponse {
        private Long planId;
        private Integer versionNo;
        private Integer year;
        private Integer month;
        private String planStatus;
        private String solveStatus;
        private String mode;
        private String strategy;
        private Integer assignmentsCreated;
        private Integer keptCount;
        private Integer unfilledCount;
        private List<UnfilledVo> unfilled = new ArrayList<>();
        private Integer softScore;
        private Map<String, Object> softDetail = new LinkedHashMap<>();
        private List<String> explanations = new ArrayList<>();
        private Map<String, Object> stats = new LinkedHashMap<>();
        private Long elapsedMs;
        private Long seed;
    }
}

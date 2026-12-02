package com.company.pm.schedule.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 月度排班矩阵：人员行 × 日期列，附带岗位需求行与缺口/待替岗明细。 */
@Data
public class MatrixVo {

    private Integer year;
    private Integer month;
    private Integer dayCount;
    /** 1..dayCount */
    private List<Integer> days = new ArrayList<>();
    private List<ShiftVo> shifts = new ArrayList<>();
    /** 按岗位排好序的人员行 */
    private List<RowVo> rows = new ArrayList<>();
    /** 岗位需求行：前端用它画「岗位分组表头 + 每天需要几人」 */
    private List<PostRowVo> posts = new ArrayList<>();
    /** 缺人明细：某天某岗位某班次差几个人 */
    private List<GapVo> gaps = new ArrayList<>();
    /** 待替岗：当天请假、岗位又缺人的人，点一下就能指定替岗 */
    private List<LeaveVo> pendingSubstitutes = new ArrayList<>();
    private Map<String, Object> stats = new LinkedHashMap<>();

    @Data
    public static class RowVo {
        private Long staffId;
        private String staffName;
        private Long postId;
        private String postName;
        private String postSchedulable;
        private String ruleLabel;
        /** 出勤天数 */
        private Integer workDays;
        /** 替岗天数 */
        private Integer substituteDays;
        /** 倒班次数：相邻两个上班日班次不同的次数（本月内） */
        private Integer switchCount;
        /** 请假天数（本月已登记且落在本月内） */
        private Integer leaveDays;
        /** 应休天数（按岗位规则折算） */
        private Integer restQuota;
        /** day → 格子 */
        private Map<Integer, CellVo> cells = new LinkedHashMap<>();
    }

    @Data
    public static class CellVo {
        private Integer day;
        private Long shiftId;
        private String shiftName;
        private String shortName;
        private String color;
        /** AUTO / MANUAL */
        private String source;
        /** 1 = 替岗 */
        private Integer isSubstitute;
        private Long substituteFor;
        private String substituteForName;
    }

    @Data
    public static class PostRowVo {
        private Long postId;
        private String postName;
        private String ruleLabel;
        private Integer staffCount;
        /** day → 当天该岗位需要几个人（所有班次合计） */
        private Map<Integer, Integer> needByDay = new LinkedHashMap<>();
        /** day → 当天该岗位实际在岗几个人 */
        private Map<Integer, Integer> gotByDay = new LinkedHashMap<>();
        /** day → 当天该岗位请假的人名，逗号分隔 */
        private Map<Integer, String> leaveByDay = new LinkedHashMap<>();
        private Integer monthNeedPersonDays;
        private Integer monthGotPersonDays;
        /** 7 项，索引 0=周一 */
        private List<Integer> demandByWeekday = new ArrayList<>();
    }

    @Data
    public static class GapVo {
        private Integer day;
        private Long postId;
        private String postName;
        private Long shiftId;
        private String shiftName;
        private Integer need;
        private Integer got;
        private Integer gap;
        /** 当天该岗位请假人员，逗号分隔，用于提示「谁请假导致缺人」 */
        private String leaveNames;
    }

    @Data
    public static class LeaveVo {
        private Integer day;
        private Long postId;
        private String postName;
        private String staffName;
        private Long staffId;
        /** 该岗位当天缺几人 */
        private Integer gap;
    }
}

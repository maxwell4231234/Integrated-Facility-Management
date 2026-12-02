package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 年度矩阵整页数据：总览 + 逐月 + 逐行 + 分系统统计 */
@Data
public class MatrixVo {

    private Integer year;
    private Integer total;
    private Integer done;
    private Integer delayed;
    private Integer overdue;
    private String rateLabel;

    /** 逐月汇总，12 条 */
    private List<MonthVo> months = new ArrayList<>();
    /** 矩阵行 */
    private List<MatrixRowVo> rows = new ArrayList<>();
    /** 按系统统计 */
    private List<GroupVo> systemStats = new ArrayList<>();
    /** 按执行方式统计 */
    private List<GroupVo> modeStats = new ArrayList<>();

    @Data
    public static class MonthVo {
        private Integer month;
        private Integer total;
        private Integer done;
        private String rateLabel;
    }

    @Data
    public static class GroupVo {
        private String code;
        private String label;
        private Integer total;
        private Integer done;
        private Integer delayed;
        private String rateLabel;
    }
}

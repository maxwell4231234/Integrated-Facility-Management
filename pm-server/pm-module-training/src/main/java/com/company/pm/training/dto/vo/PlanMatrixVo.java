package com.company.pm.training.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 年度培训计划矩阵：行 = 培训主题，列 = 12 个月。
 *
 * <p>一行同时带两块信息：左边是台账字段（编号/主题/形式/对象/讲师/课时/实施/状态），
 * 右边是 12 个月的颜色格。所以前端一页就能把台账和排期画在同一张表里，
 * 不必再调详情接口补字段。
 *
 * <p>格子里不写字，只用颜色表达状态：完成（绿）/ 待开始（蓝）/ 逾期（黄）。
 */
@Data
public class PlanMatrixVo {

    private Integer year;

    /** 全年培训次数（= 所有行命中月份之和） */
    private Integer total;
    /** 已完成次数 */
    private Integer done;
    /** 待开始次数 */
    private Integer pending;
    /** 逾期次数 */
    private Integer overdue;
    /** 完成率文案，如 62.5% */
    private String rateLabel;

    /** 逐月汇总，12 条 */
    private List<MonthVo> months = new ArrayList<>();

    /** 矩阵行 */
    private List<RowVo> rows = new ArrayList<>();

    @Data
    public static class MonthVo {
        private Integer month;
        /** 该月安排了多少次培训 */
        private Integer total;
        private Integer done;
        private Integer pending;
        private Integer overdue;
    }

    @Data
    public static class RowVo {
        private Long id;
        private String planNo;
        private String topic;
        /** 培训内容摘要，列表里截断显示，详情弹窗看全 */
        private String content;
        private String target;
        private String trainer;
        private Integer planMonth;
        /** 培训月份列表，编辑弹窗回显用 */
        private List<Integer> months;
        /** 3、9 月 */
        private String monthsLabel;
        private java.math.BigDecimal hours;
        /** MONTH / QUARTER / HALF / YEAR */
        private String cycle;
        /** 月度 / 季度 / 半年 / 年度 */
        private String cycleLabel;
        /** CENTER / ONSITE / ONLINE */
        private String form;
        private String formLabel;
        /** DRAFT / PUBLISHED / CLOSED */
        private String status;
        /** 计划流程态：草稿 / 已发布 / 已关闭 */
        private String statusLabel;
        /** 起始月文案，如「3 月起」 */
        private String startLabel;
        /** 实施次数（台账「实施情况」列） */
        private Integer recordCount;
        /** 是否已实施（有实施记录） */
        private Boolean implemented;
        /** 最近一次实施日期 */
        private java.time.LocalDate lastDate;
        /** 参训人次合计 */
        private Integer attendeeTotal;
        /** 计划级课件份数 */
        private Integer attachCount;
        /** 12 个格子，索引 0 = 1 月 */
        private List<CellVo> cells = new ArrayList<>();
        /** 该行已完成次数 */
        private Integer doneCount;
        /** 该行全年次数 */
        private Integer totalCount;
        private String rateLabel;
    }

    @Data
    public static class CellVo {
        private Integer month;
        /** 该月是否安排了培训（周期推出来的 ∪ 手工加排的） */
        private Boolean hit;
        /** true = 周期里没有这个月，是点格子手工加排的（去掉人工设置就回到「不排期」） */
        private Boolean added;
        /** DONE / PENDING / OVERDUE */
        private String status;
        /** 完成 / 待开始 / 逾期 */
        private String statusLabel;
        /** true = 人工设置过，改为自动推导可清空 */
        private Boolean manual;
        /** 该月实施记录条数 */
        private Integer recordCount;
    }
}

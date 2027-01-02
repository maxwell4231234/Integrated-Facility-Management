package com.company.pm.energy.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 能源看板聚合结果（/api/energy/analysis）。
 *
 * <p>所有环比/同比/达成率都在服务端按口径算好：百分数保留 1 位小数，基期为 0 或缺数据时返回
 * {@code null}（全局 non_null 序列化下字段不输出，前端显示「—」）。
 */
@Data
public class EnergyAnalysisVo {

    private Integer year;
    /** 选中的月份 1-12 */
    private Integer month;
    /** YTD 口径月数：当前年 = 当前月；往年 = 12；未来年 = 0 */
    private Integer ytdMonths;
    /** 选中的能源类型，null = 全部能源 */
    private String energyType;

    // -------------------- KPI（全部能源，金额可跨类型合计）

    /** 年累计实际费用（元） */
    private BigDecimal ytdAmount;
    /** 年累计预算（同期 1..M 月之和） */
    private BigDecimal ytdBudget;
    /** 年度预算执行率（YTD）% */
    private Double ytdRate;
    /** 全年预算（1..12 月之和） */
    private BigDecimal annualBudget;
    /** 全年预算完成度 % = YTD 实际 ÷ 全年预算 */
    private Double annualCompletionRate;
    /** 年累计费用同比 % */
    private Double ytdAmountYoy;

    /** 选中月费用合计（null = 当月未录入） */
    private BigDecimal monthActualAmount;
    /** 选中月预算合计（0 = 未编） */
    private BigDecimal monthBudgetAmount;
    /** 选中月预算达成率 % */
    private Double monthRate;
    /** 选中月费用环比 % */
    private Double monthAmountMom;
    /** 选中月费用同比 % */
    private Double monthAmountYoy;
    /** 选中月达成率较上月变化（百分点） */
    private Double monthRateDeltaPp;

    /** 选中能源类型 + 选中月的指标（energyType=null 时为全部能源；用量不可跨类型合计，故为 null） */
    private Selected selected;

    /** 分能源类型年度/选中月汇总（固定 4 项，顺序：水/电/燃气/燃油） */
    private List<TypeSummary> types = new ArrayList<>();

    /** 1-12 月序列（趋势图与月度明细表用） */
    private List<MonthPoint> months = new ArrayList<>();

    @Data
    public static class TypeSummary {
        private String energyType;
        private String label;
        private String unit;

        // 年度（YTD / 全年）
        private BigDecimal ytdConsumption;
        private BigDecimal ytdAmount;
        private BigDecimal ytdBudget;
        private BigDecimal annualConsumption;
        private BigDecimal annualAmount;
        private BigDecimal annualBudget;
        /** 年平均单价（元/单位，4 位小数）= YTD 费用 ÷ YTD 用量 */
        private Double avgUnitPrice;
        /** 年度预算执行率（YTD）% */
        private Double ytdRate;
        /** 全年预算完成度 % */
        private Double annualCompletionRate;
        /** 年累计用量同比 % / 费用同比 % */
        private Double consumptionYoy;
        private Double amountYoy;

        // 选中月
        private Integer month;
        private Boolean monthSaved;
        private BigDecimal monthConsumption;
        private BigDecimal monthUnitPrice;
        private BigDecimal monthAmount;
        private BigDecimal monthBudget;
        private Double monthRate;
        private Double monthConsumptionMom;
        private Double monthConsumptionYoy;
        private Double monthAmountMom;
        private Double monthAmountYoy;
    }

    @Data
    public static class TypePoint {
        private String energyType;
        private Boolean saved;
        private BigDecimal consumption;
        private BigDecimal unitPrice;
        private BigDecimal amount;
        private BigDecimal budget;
        private Double rate;
        private Double consumptionMom;
        private Double consumptionYoy;
        private Double amountMom;
        private Double amountYoy;
    }

    @Data
    public static class MonthPoint {
        private Integer month;
        private Boolean saved;
        /** 当月费用合计，null = 未录入 */
        private BigDecimal actualAmount;
        private BigDecimal budgetAmount;
        private Double rate;
        private Double amountMom;
        private Double amountYoy;
        /** 按能源类型索引，顺序：水/电/燃气/燃油 */
        private Map<String, TypePoint> types = new LinkedHashMap<>();
    }

    @Data
    public static class Selected {
        private String energyType;
        private Integer month;
        private Boolean saved;
        private BigDecimal consumption;
        private BigDecimal unitPrice;
        private BigDecimal amount;
        private BigDecimal budget;
        private Double rate;
        private Double consumptionMom;
        private Double consumptionYoy;
        private Double amountMom;
        private Double amountYoy;
    }
}

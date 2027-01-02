package com.company.pm.energy.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 年度预算矩阵：行=4 类能源（+ 合计行由前端按 monthTotals 渲染），列=1..12 月 + 年合计 */
@Data
public class BudgetMatrixVo {

    private Integer year;
    /** 4 类能源，按水/电/燃气/燃油 */
    private List<TypeRow> types;
    /** 每月 4 类合计（长度 12，下标 0 = 1 月） */
    private List<BigDecimal> monthTotals;
    /** 全年合计 */
    private BigDecimal grandTotal;

    @Data
    public static class TypeRow {
        private String energyType;
        private String label;
        private String unit;
        /** 1..12 月预算（长度 12，下标 0 = 1 月；0 = 未编） */
        private List<BigDecimal> months;
        private BigDecimal total;
    }
}

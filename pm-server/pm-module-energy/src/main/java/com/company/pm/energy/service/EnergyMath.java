package com.company.pm.energy.service;

import com.company.pm.common.exception.BizException;
import com.company.pm.energy.constant.EnmConstants;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * 能源指标计算工具：金额、百分比、环比/同比、均值与入参解析。
 * 口径统一在这里，避免各服务各算一套舍入。
 */
public final class EnergyMath {

    private EnergyMath() {
    }

    public static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public static BigDecimal s2(BigDecimal v) {
        return nz(v).setScale(EnmConstants.SCALE_AMOUNT, RoundingMode.HALF_UP);
    }

    public static BigDecimal s3(BigDecimal v) {
        return nz(v).setScale(EnmConstants.SCALE_CONSUMPTION, RoundingMode.HALF_UP);
    }

    public static BigDecimal s4(BigDecimal v) {
        return nz(v).setScale(EnmConstants.SCALE_PRICE, RoundingMode.HALF_UP);
    }

    /** 费用 = ROUND(用量 × 单价, 2) */
    public static BigDecimal amount(BigDecimal consumption, BigDecimal unitPrice) {
        return nz(consumption).multiply(nz(unitPrice)).setScale(EnmConstants.SCALE_AMOUNT, RoundingMode.HALF_UP);
    }

    /**
     * 百分比（numerator ÷ denominator × 100），保留 1 位小数。
     * 分母为 null 或 0 → null（前端显示「—」）。
     */
    public static Double pct(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null || denominator.signum() == 0) {
            return null;
        }
        return numerator.multiply(BigDecimal.valueOf(100))
                .divide(denominator, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /**
     * 环比/同比变化率 = (current − base) ÷ base × 100，保留 1 位小数。
     * 基期缺数据（null）或为 0 → null；current 允许为 0（得到 -100.0）。
     */
    public static Double changePct(BigDecimal current, BigDecimal base) {
        if (current == null || base == null || base.signum() == 0) {
            return null;
        }
        return current.subtract(base).multiply(BigDecimal.valueOf(100))
                .divide(base, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /** 加权平均单价（保留 4 位）：金额 ÷ 用量；用量为 0 → null */
    public static Double avg4(BigDecimal amount, BigDecimal quantity) {
        if (amount == null || quantity == null || quantity.signum() == 0) {
            return null;
        }
        return amount.divide(quantity, 4, RoundingMode.HALF_UP).doubleValue();
    }

    /** 年份入参：为空取当前年，范围 2000-2100 */
    public static int resolveYear(Integer yearParam) {
        if (yearParam == null) {
            return LocalDate.now().getYear();
        }
        if (!EnmConstants.validYear(yearParam)) {
            throw BizException.param("年份必须在 " + EnmConstants.MIN_YEAR + "-" + EnmConstants.MAX_YEAR + " 之间");
        }
        return yearParam;
    }

    /** 月份入参：为空取当前月，范围 1-12 */
    public static int resolveMonth(Integer monthParam) {
        if (monthParam == null) {
            return LocalDate.now().getMonthValue();
        }
        if (!EnmConstants.validMonth(monthParam)) {
            throw BizException.param("月份必须在 1-12 之间");
        }
        return monthParam;
    }
}

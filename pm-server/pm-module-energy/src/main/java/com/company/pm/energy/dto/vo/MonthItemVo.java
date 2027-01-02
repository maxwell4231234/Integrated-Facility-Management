package com.company.pm.energy.dto.vo;

import lombok.Data;

import java.math.BigDecimal;

/** 某月某类能源的明细（列表与录入弹窗共用；prev* 仅弹窗回显时填） */
@Data
public class MonthItemVo {

    private String energyType;
    private String label;
    private String unit;
    private Boolean saved;
    private BigDecimal consumption;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private String remark;

    /** 上月单价（用于录入弹窗默认带出；上月无记录时为 null） */
    private BigDecimal prevUnitPrice;
    /** 上月年月，如 2026-12 */
    private String prevYearMonth;
}

package com.company.pm.supplier.dto.request;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 履约评价入参。
 * 总分与等级一律后端算，不接受前端传值——否则改包就能给自己刷个 A。
 * 四项评分全部必填：缺一项的加权总分没有意义。
 */
@Data
public class EvalSaveRequest {

    private Long supplierId;
    /** YYYY 或 YYYY-H1 / YYYY-H2，同供应商同周期唯一 */
    private String period;
    /** 质量，权重 40% */
    private BigDecimal scoreQuality;
    /** 交付，权重 30% */
    private BigDecimal scoreDelivery;
    /** 服务，权重 20% */
    private BigDecimal scoreService;
    /** 价格，权重 10% */
    private BigDecimal scorePrice;
    /** 评价日期，留空取当天 */
    private LocalDate evalDate;
    private String remark;
}

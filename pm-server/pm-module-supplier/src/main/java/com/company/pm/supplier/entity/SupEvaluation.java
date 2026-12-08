package com.company.pm.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 供应商履约评价（sup_evaluation）。按年度一条，(supplier_id, period) 唯一。
 * 总分与等级在保存时计算并落库，同时回写 sup_supplier.level。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sup_evaluation")
public class SupEvaluation extends BaseEntity {

    private Long supplierId;
    /** YYYY 或 YYYY-H1 / YYYY-H2；同供应商同周期唯一 */
    private String period;
    /** 质量，权重 40% */
    private BigDecimal scoreQuality;
    /** 交付，权重 30% */
    private BigDecimal scoreDelivery;
    /** 服务，权重 20% */
    private BigDecimal scoreService;
    /** 价格，权重 10% */
    private BigDecimal scorePrice;
    private BigDecimal totalScore;
    /** A/B/C/D */
    private String grade;
    private LocalDate evalDate;
    private Long evaluatorId;
    /** 评价人姓名快照，改名不改历史 */
    private String evaluatorName;
    private String remark;
}

package com.company.pm.energy.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 能源管理-月度费用预算。
 * 每（年、月、能源类型）一条，金额单位元；金额为 0 或没有记录 = 该月未编预算；
 * 年预算 = 1..12 月之和，不单独存年度预算表。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("enm_budget")
public class EnmBudget extends BaseEntity {

    private Integer year;
    private Integer month;
    /** WATER / ELECTRIC / GAS / FUEL */
    private String energyType;
    private BigDecimal amount;
    private String remark;
}

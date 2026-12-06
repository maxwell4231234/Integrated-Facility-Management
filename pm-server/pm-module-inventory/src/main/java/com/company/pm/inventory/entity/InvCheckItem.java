package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/** 盘点明细 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_check_item")
public class InvCheckItem extends BaseEntity {
    private Long checkId;
    private Long materialId;
    private Long locationId;
    private BigDecimal bookQty;
    private BigDecimal actualQty;
    private BigDecimal diffQty;
    private String reason;
}

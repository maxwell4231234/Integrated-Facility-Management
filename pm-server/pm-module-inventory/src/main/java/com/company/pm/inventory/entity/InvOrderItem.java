package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/** 出入库明细行 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_order_item")
public class InvOrderItem extends BaseEntity {
    private Long orderId;
    private Long materialId;
    private Long locationId;
    private BigDecimal qty;
    private BigDecimal refPrice;
    private String note;
}

package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 库存流水（唯一真相，只增不改） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_stock_flow")
public class InvStockFlow extends BaseEntity {
    private Long materialId;
    private Long warehouseId;
    private Long locationId;
    private String direction;
    private BigDecimal qty;
    private BigDecimal beforeQty;
    private BigDecimal afterQty;
    private String bizType;
    private Long orderId;
    private Long orderItemId;
    private LocalDate occurDate;
}

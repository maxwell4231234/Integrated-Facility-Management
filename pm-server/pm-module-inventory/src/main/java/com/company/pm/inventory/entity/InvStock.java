package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存台账（派生聚合，qty 由流水回算） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_stock")
public class InvStock extends BaseEntity {
    private Long warehouseId;
    private Long locationId;
    private Long materialId;
    private BigDecimal qty;
    private LocalDateTime lastInAt;
    private LocalDateTime lastOutAt;
}

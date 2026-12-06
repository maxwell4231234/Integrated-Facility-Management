package com.company.pm.inventory.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 库存流水 VO */
@Data
public class FlowVo {
    private Long id;
    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unit;
    private Long warehouseId;
    private String warehouseName;
    private Long locationId;
    private String locationName;
    private String direction;
    private String directionLabel;
    private BigDecimal qty;
    private BigDecimal beforeQty;
    private BigDecimal afterQty;
    private String bizType;
    private String bizTypeLabel;
    private Long orderId;
    private String orderNo;
    private LocalDate occurDate;
    private LocalDateTime createdAt;
}

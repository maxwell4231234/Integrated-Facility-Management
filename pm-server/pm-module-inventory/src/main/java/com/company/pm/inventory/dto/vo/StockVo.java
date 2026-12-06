package com.company.pm.inventory.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存台账 VO */
@Data
public class StockVo {
    private Long id;
    private Long warehouseId;
    private String warehouseName;
    private Long locationId;
    private String locationName;
    private Long materialId;
    private String materialCode;
    private String materialName;
    private String kind;
    private String kindLabel;
    private String spec;
    private String unit;
    private BigDecimal refPrice;
    private BigDecimal qty;
    private BigDecimal minStock;
    private Boolean lowStock;
    private LocalDateTime lastInAt;
    private LocalDateTime lastOutAt;
}

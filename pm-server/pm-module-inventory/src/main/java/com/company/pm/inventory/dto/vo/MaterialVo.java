package com.company.pm.inventory.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 物料档案 VO（含实时库存合计） */
@Data
public class MaterialVo {
    private Long id;
    private String code;
    private String name;
    private Long categoryId;
    private String categoryName;
    private String kind;
    private String kindLabel;
    private String spec;
    private String unit;
    private BigDecimal refPrice;
    private BigDecimal minStock;
    private BigDecimal maxStock;
    private Integer shelfLifeDays;
    private Long defaultWarehouseId;
    private String defaultWarehouseName;
    private String barcode;
    private String remark;
    private Integer active;
    /** 实时库存合计（跨库房汇总） */
    private BigDecimal totalQty;
    /** 是否低库存 */
    private Boolean lowStock;
    private LocalDateTime createdAt;
}

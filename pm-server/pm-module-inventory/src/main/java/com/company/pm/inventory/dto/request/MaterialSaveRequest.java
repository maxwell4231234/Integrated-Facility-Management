package com.company.pm.inventory.dto.request;

import lombok.Data;

import java.math.BigDecimal;

/** 物料档案保存请求 */
@Data
public class MaterialSaveRequest {
    private String code;
    private String name;
    private Long categoryId;
    private String kind;
    private String spec;
    private String unit;
    private BigDecimal refPrice;
    private BigDecimal minStock;
    private BigDecimal maxStock;
    private Integer shelfLifeDays;
    private Long defaultWarehouseId;
    private String barcode;
    private String remark;
    private Integer active;
}

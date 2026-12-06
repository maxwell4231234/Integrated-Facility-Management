package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/** 物料档案（一物一码） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_material")
public class InvMaterial extends BaseEntity {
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
    private String linkedModule;
    private Long linkedObjectId;
    private String remark;
    private Integer active;
}

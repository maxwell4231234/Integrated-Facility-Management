package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 货位（库房下，可选） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_location")
public class InvLocation extends BaseEntity {
    private Long warehouseId;
    private String code;
    private String name;
    private Integer sortNo;
    private Integer active;
}

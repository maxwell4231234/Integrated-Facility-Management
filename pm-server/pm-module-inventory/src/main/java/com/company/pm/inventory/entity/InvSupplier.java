package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 供应商 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_supplier")
public class InvSupplier extends BaseEntity {
    private String code;
    private String name;
    private String contact;
    private String phone;
    private String address;
    private String taxNo;
    private String remark;
    private Integer active;
}

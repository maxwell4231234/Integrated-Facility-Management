package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 库房 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_warehouse")
public class InvWarehouse extends BaseEntity {
    private String code;
    private String name;
    private String manager;
    private String phone;
    private String address;
    private String remark;
    private Integer active;
}

package com.company.pm.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 供应商联系人（sup_contact）。一商多联系人，is_primary=1 的唯一。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sup_contact")
public class SupContact extends BaseEntity {

    private Long supplierId;
    private String name;
    private String position;
    private String phone;
    private String email;
    /** 1 = 主联系人，同一供应商下唯一 */
    private Integer isPrimary;
    private String remark;
}

package com.company.pm.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 供应商主档（sup_supplier）。一商一码，code 全局唯一。
 * status 表达准入资格（PENDING/QUALIFIED/SUSPENDED/BLACKLIST），不表达合作状态；
 * level 由最近一个年度的履约评价回写，不实时计算。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sup_supplier")
public class SupSupplier extends BaseEntity {

    /** 供应商编码，SUP-0001，自动生成 */
    private String code;
    /** 供应商全称 */
    private String name;
    private String shortName;
    /** 统一社会信用代码，非空时唯一 */
    private String creditCode;
    /** SERVICE / ENGINEERING / MATERIAL / LEASE / OTHER */
    private String supplierType;
    /** PENDING / QUALIFIED / SUSPENDED / BLACKLIST */
    private String status;
    /** A/B/C/D，评价回写 */
    private String level;
    /** 主联系人（冗余字段，便于列表展示） */
    private String contact;
    private String phone;
    private String email;
    private String address;
    private String taxNo;
    private String bankName;
    private String bankAccount;
    /** 品类范围（预留，本期只存不校验） */
    private String categoryScope;
    /** 合作起始日 */
    private LocalDate cooperateStart;
    /** 准入日期，PENDING → QUALIFIED 时写入 */
    private LocalDate enterDate;
    private Integer active;
    private String remark;
}

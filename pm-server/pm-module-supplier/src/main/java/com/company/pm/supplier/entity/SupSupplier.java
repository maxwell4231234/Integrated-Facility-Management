package com.company.pm.supplier.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 供应商主档（sup_supplier）。一商一码，code 全局唯一。
 * status 表达准入资格（PENDING/QUALIFIED/SUSPENDED/BLACKLIST），不表达合作状态；
 * level 由最近一个年度的履约评价回写，不实时计算。
 *
 * <p>可选字段标注 {@code updateStrategy = ALWAYS}：MyBatis-Plus 默认忽略 null 字段，
 * 不标的话用户在编辑弹窗里把税号/开户行/地址清空后保存，库里还是老值。
 * 注意 {@code status} 不在此列——它只能由 {@code SupSupplierService#changeStatus} 修改。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sup_supplier")
public class SupSupplier extends BaseEntity {

    /** 供应商编码，SUP-0001，自动生成 */
    private String code;
    /** 供应商全称 */
    private String name;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String shortName;
    /** 统一社会信用代码，非空时唯一 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String creditCode;
    /** SERVICE / ENGINEERING / MATERIAL / LEASE / OTHER */
    private String supplierType;
    /** PENDING / QUALIFIED / SUSPENDED / BLACKLIST */
    private String status;
    /** A/B/C/D，评价回写；没有评价时需要能清空，故 updateStrategy = ALWAYS */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String level;
    /** 主联系人（冗余字段，便于列表展示） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String contact;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String phone;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String email;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String address;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String taxNo;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String bankName;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String bankAccount;
    /** 品类范围（预留，本期只存不校验） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String categoryScope;
    /** 合作起始日 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate cooperateStart;
    /** 准入日期，PENDING → QUALIFIED 时写入 */
    private LocalDate enterDate;
    private Integer active;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}

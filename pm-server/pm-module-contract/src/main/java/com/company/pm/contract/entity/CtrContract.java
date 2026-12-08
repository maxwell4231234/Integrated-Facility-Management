package com.company.pm.contract.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 合同台账（ctr_contract）。合同号唯一。
 * status 存终态，展示时按 effective_end 计算；扫描件只存一份（file_path），多附件需求后续再加子表。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ctr_contract")
public class CtrContract extends BaseEntity {

    /** 合同编号，全局唯一，如 HT-2026-001 */
    private String contractNo;
    /** 合同名称 */
    private String name;
    /** 乙方（服务/施工单位）。选供应商时由后端用供应商名称回填，历史合同保留原手填值 */
    private String partyB;
    /** 乙方对应的供应商主档 id（sup_supplier）。历史合同为 null，不强行回填 */
    // ALWAYS：编辑时把乙方从「供应商」改回「手填」需要能把 supplier_id 写回 NULL，
    // 而 MyBatis-Plus 默认忽略 null 字段。三处 updateById 都是先读整行再更新，不会误清。
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long supplierId;
    /** 类型：SERVICE / ENGINEERING / PURCHASE；列名用 contract_type 规避关键字 */
    @TableField("contract_type")
    private String type;
    private LocalDate signDate;
    private LocalDate effectiveStart;
    private LocalDate effectiveEnd;
    /** 合同金额（元） */
    private BigDecimal amount;
    /** 付款方式：MONTH / QUARTER / HALF_YEAR / YEAR / ONCE / PROGRESS */
    private String payMethod;
    private String contact;
    private String phone;
    /** 扫描件相对路径（attachment-root 下） */
    private String filePath;
    private String fileName;
    /** ACTIVE 生效中 / EXPIRED 已到期 / TERMINATED 已终止 */
    private String status;
    private LocalDate terminateDate;
    private String terminateReason;
    private String remark;
}

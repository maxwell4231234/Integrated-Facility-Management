package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 维保项目（mnt_item）——「项目库」的一条。排程由它推算出来：
 * 周期 + 起始月 + 基准日 → 全年每一次作业的具体日期。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mnt_item")
public class MntItem extends BaseEntity {

    /** 维保名称，同一项目库内唯一（导入按名称匹配新旧） */
    private String name;
    /** 所属系统，见 MntConstants.SYSTEMS */
    private String system;
    /** 执行方式：SELF 自维保 / OUT 委外维保 */
    private String mode;
    /** 维保周期：HALF / MONTH / QUARTER / HALF_YEAR / YEAR */
    private String cycle;
    /** 维保内容描述 */
    private String content;
    /** 执行责任方（班组或人，自由文本） */
    private String owner;
    /** 维保单位，委外时填 */
    private String vendor;
    /** 合同编号 */
    private String contractNo;
    private LocalDate contractStart;
    private LocalDate contractEnd;

    /** 关联设备（eqp_asset.id），可空：老项目不挂设备也能正常排程 */
    private Long eqpId;

    /** 起始月 1-12 */
    private Integer startMonth;
    /** 每月基准日 1-28 */
    private Integer anchorDay;
    /** 1 启用 / 0 停用；停用的项目不再排程，但历史作业保留 */
    private Integer active;
    private String remark;
}

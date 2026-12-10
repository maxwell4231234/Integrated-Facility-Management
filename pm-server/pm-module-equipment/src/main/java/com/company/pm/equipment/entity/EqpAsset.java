package com.company.pm.equipment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 设备台账（eqp_asset）：一物一码，一台设备一条记录。
 * 编号 eqpNo 生成后不回收——报废设备的历史记录还要靠它对上。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eqp_asset")
public class EqpAsset extends BaseEntity {

    /** 设备编号，唯一，如 HVAC-B1-012 */
    private String eqpNo;
    /** 财务资产编号，可空 */
    private String assetNo;
    private String name;
    private Long categoryId;
    /** 所属系统，默认取分类 */
    private String system;
    private Long locationId;
    /** 补充位置描述，如「2# 机组东侧」 */
    private String installPlace;

    private String brand;
    private String model;
    private String serialNo;
    /** 功率 / 容量，如 75kW */
    private String power;
    /** 关键规格摘要，列表页展示用 */
    private String spec;

    /** 责任人 / 班组 */
    private String keeper;
    /** 供应商 / 安装单位 */
    private String vendor;
    /** 关联合同 id（采购 / 维保 / 租赁） */
    private Long contractId;

    private LocalDate installDate;
    private LocalDate acceptDate;
    /** 质保到期 */
    private LocalDate warrantyEnd;
    /** 设计寿命（年） */
    private Integer designLife;
    private LocalDate scrapDate;

    /** STOCK / IN_USE / REPAIR / IDLE / STOPPED / SCRAPPED */
    private String status;
    /** A / B / C */
    private String critical;
    /** 1 在账 / 0 已报废 */
    private Integer active;
    /** 数量，一期固定 1（一物一码） */
    private Integer qty;
    private String remark;
    /** 二维码标签最近打印时间 */
    private LocalDateTime qrPrintedAt;
    /** 责任人用户 id（点检按人派单用）。keeper 是姓名文本，这个是可派单的账号 */
    private Long keeperId;
    /** 二维码版本，+1 即旧标签失效；点检扫码校验签名时会比对 */
    private Integer qrVer;
}

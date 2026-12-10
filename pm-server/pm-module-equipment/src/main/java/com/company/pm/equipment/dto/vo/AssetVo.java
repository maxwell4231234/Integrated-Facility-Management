package com.company.pm.equipment.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 设备列表行 */
@Data
public class AssetVo {

    private Long id;
    private String eqpNo;
    private String assetNo;
    private String name;
    private Long categoryId;
    private String categoryName;
    private String system;
    private String systemLabel;
    private Long locationId;
    private String locationName;
    /** 位置全路径，如 A 栋 / B1 / 水泵房 */
    private String locationPath;
    private String installPlace;

    private String brand;
    private String model;
    private String serialNo;
    private String power;
    private String spec;

    private String keeper;
    /** 责任人用户 id，为空表示只有姓名、点检派单会走兜底分组 */
    private Long keeperId;
    private String vendor;
    private Long contractId;

    private LocalDate installDate;
    private LocalDate acceptDate;
    private LocalDate warrantyEnd;
    private Integer designLife;
    private LocalDate scrapDate;

    private String status;
    private String statusLabel;
    private String critical;
    private String criticalLabel;
    private Integer active;
    private Integer qty;
    private String remark;
    private LocalDateTime qrPrintedAt;

    /** 关联的维保项目数 */
    private Integer mntCount;
    /** 最近一次实施 / 下次计划 */
    private String lastMntDate;
    private String nextMntDate;
    /** 质保剩余天数，负数表示已过期；null 表示没填质保 */
    private Long warrantyDays;
    /** 已使用年限（安装日期起算，保留一位小数） */
    private Double ageYears;
}

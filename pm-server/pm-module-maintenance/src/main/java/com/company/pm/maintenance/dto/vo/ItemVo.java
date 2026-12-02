package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 项目库行 */
@Data
public class ItemVo {

    private Long id;
    private String name;
    private String system;
    private String systemLabel;
    private String mode;
    private String modeLabel;
    private String cycle;
    private String cycleLabel;
    private String content;
    private String owner;
    private String vendor;
    private String contractNo;
    private LocalDate contractStart;
    private LocalDate contractEnd;
    private Integer startMonth;
    private Integer anchorDay;
    private Integer active;
    private String remark;
    private LocalDateTime createdAt;

    /** 统计年度内计划次数 / 已完成次数 */
    private Integer planCount;
    private Integer doneCount;
    private String rateLabel;
    /** 合同剩余天数：null 未填，负数已过期 */
    private Long contractDaysLeft;
    /** normal / expiring(90天内) / expired */
    private String contractStatus;
}

package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.time.LocalDate;

/** 派工单 / 作业详情 */
@Data
public class WorkVo {

    private Long id;
    private Integer year;
    private Integer month;
    private Integer seq;
    private String half;
    /** 显示用序号，如「上」「下」；半月格显示「1/2」 */
    private String seqLabel;

    private String cycleCode;
    private String cycleLabel;
    private LocalDate planDate;
    /** 星期几：周一 / 周二 … */
    private String weekLabel;
    /** 计划周：该月第几周（1-7 日为第 1 周） */
    private Integer planWeek;
    /** 「第 2 周」 */
    private String planWeekLabel;
    /** 「01.08–01.14」 */
    private String weekRange;

    private String status;
    private String statusLabel;
    private LocalDate doneDate;
    private String inspector;
    /** 维保人系统用户 id；手填外部人员为空 */
    private Long inspectorId;
    private String workOrder;
    private String note;

    private Long itemId;
    private String itemName;
    private String system;
    private String systemLabel;
    private String mode;
    private String modeLabel;
    private String content;
    private String owner;
    private String vendor;
    private String contractNo;
    private LocalDate contractEnd;

    private Integer attachCount;
    /** 计划日期已过且未完成 */
    private Boolean overdue;
}

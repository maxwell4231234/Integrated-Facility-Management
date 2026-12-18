package com.company.pm.maintenance.dto.query;

import lombok.Data;

import java.time.LocalDate;

/**
 * 派工单 / 待办查询结果行（作业 + 项目属性）。
 * 供内部 Mapper 使用，对外再转成 WorkVo。
 */
@Data
public class MonthRow {

    private Long id;
    private Integer year;
    private Integer month;
    private Integer seq;
    private String half;
    private String cycleCode;
    private LocalDate planDate;
    private String status;
    private LocalDate doneDate;
    private String inspector;
    private Long inspectorId;
    private String workOrder;
    private String note;

    private Long itemId;
    private String itemName;
    private String system;
    private String mode;
    private String content;
    private String owner;
    private String vendor;
    private String contractNo;

    private Integer attachN;
    private Integer totalN;
    private Integer doneN;
}

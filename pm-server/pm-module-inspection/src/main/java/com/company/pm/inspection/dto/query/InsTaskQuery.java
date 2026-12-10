package com.company.pm.inspection.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 任务列表查询：日期 / 状态 / 设备 / 执行人 / 计划 多维筛选 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InsTaskQuery extends InsBaseQuery {

    private LocalDate bizDate;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private Long planId;
    private String status;
    private String targetType;
    private Long targetId;
    /** 指定人（assignee_id） */
    private Long assigneeId;
    /** 指定分组（assignee_group_id） */
    private Long assigneeGroupId;
    private String source;
}

package com.company.pm.task.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 任务分页查询。status 传 OVERDUE 时按「计划结束已过且非终态」过滤。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TaskQuery extends PageQuery {

    private String keyword;
    private String taskType;
    private String priority;
    private String status;
    private Long ownerUserId;
    private LocalDate planStartFrom;
    private LocalDate planStartTo;
    /** 只看逾期 */
    private Boolean overdueOnly;
    /** 只看交付物不全（必备未验收） */
    private Boolean missingDeliverableOnly;
}

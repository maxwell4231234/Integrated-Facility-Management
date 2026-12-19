package com.company.pm.task.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 任务分页查询。
 * status 传 OVERDUE 时按「计划结束已过且非终态」过滤；
 * status 为具体状态（TODO/DOING/DONE/CANCELLED）与 overdueOnly 为叠加（AND）关系：
 * 两者同时传时取交集（如 DOING + overdueOnly = 进行中且已逾期）；要单独看逾期请传 status=OVERDUE 或清空 status。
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
    /** 只看逾期（与具体 status 叠加） */
    private Boolean overdueOnly;
    /** 只看交付物不全（必备未验收） */
    private Boolean missingDeliverableOnly;
}

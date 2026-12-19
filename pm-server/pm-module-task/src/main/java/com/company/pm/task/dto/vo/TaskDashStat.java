package com.company.pm.task.dto.vo;

import lombok.Data;

/**
 * 任务概览的 SQL 聚合结果（Mapper 一次查询返回）。
 * total 含全部状态（含已取消）；doneRate 分母 = total - cancelled（排除已取消）。
 */
@Data
public class TaskDashStat {

    private Long total;
    private Long doing;
    private Long done;
    private Long cancelled;
    /** 逾期：未终止（非 DONE/CANCELLED）且 plan_end < today */
    private Long overdue;
    /** 近 7 天到期：未终止且 today <= plan_end <= today + 7 */
    private Long expiring7;
}

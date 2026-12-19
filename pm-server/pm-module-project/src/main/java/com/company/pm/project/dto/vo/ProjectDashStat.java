package com.company.pm.project.dto.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 工程概览的 SQL 聚合结果（Mapper 一次查询返回，避免把整表工程加载进内存）。
 * 口径与 PrjConstants 一致：未结项 = 非 DONE/ACCEPTED；金额取工程 amount 求和。
 */
@Data
public class ProjectDashStat {

    /** 工程总数 */
    private Long total;
    private Long planning;
    private Long bidding;
    private Long preparing;
    private Long doing;
    private Long done;
    private Long accepted;
    /** 逾期（未结项且计划完工日已过） */
    private Long overdue;
    /** 长期未更新（未结项且基线日早于 today - STALE_DAYS） */
    private Long stale;
    /** 未结项个数 / 未结项进度之和（平均进度在 Java 侧四舍五入） */
    private Long openCount;
    private Long progressSum;
    /** 全部工程金额合计 / 未结项金额合计 */
    private BigDecimal amountTotal;
    private BigDecimal amountOpen;
}

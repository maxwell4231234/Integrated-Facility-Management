package com.company.pm.task.dto.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 任务概览统计（S6-04 口径）。
 * <ul>
 *   <li>total：全部任务数（含已取消）；doing/done：对应状态数；overdue：非终态且计划结束已过。</li>
 *   <li>expiring7：非终态且计划结束日在 [今天, 今天+7] 的任务数。</li>
 *   <li>doneRateLabel：完成率 = done / (total - cancelled)，分母为 0 显示 "-"。已取消不进分母。</li>
 *   <li>expiringList：非终态且计划结束日 <= 今天+7（含历史逾期）的 Top20，
 *       排序为「已逾期在前（最久逾期在前）→ 近 7 天到期（计划结束日升序）」。</li>
 *   <li>monthly：按计划开始日期 planStart 的月份统计（不区分年份）；total 含全部状态（与总览 total 同口径，
 *       无 planStart 的任务不进月度），done 为该月中状态 DONE 的数量。</li>
 * </ul>
 */
@Data
public class DashboardVo {

    private int total;
    private int doing;
    private int overdue;
    private int expiring7;
    private int done;
    private String doneRateLabel;
    /** 预警清单：历史逾期 + 近 7 天到期（已逾期在前，最多 20 条） */
    private List<TaskVo> expiringList = new ArrayList<>();
    /** 逐月分布（按 planStart 月份，1-12 月固定 12 项） */
    private List<MonthCount> monthly = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MonthCount {
        private int month;
        private int total;
        private int done;
    }
}

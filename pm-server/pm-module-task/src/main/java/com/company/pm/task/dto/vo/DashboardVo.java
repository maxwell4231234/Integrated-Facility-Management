package com.company.pm.task.dto.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 任务概览统计。
 */
@Data
public class DashboardVo {

    private int total;
    private int doing;
    private int overdue;
    private int expiring7;
    private int done;
    private String doneRateLabel;
    /** 近 7 天到期 + 已逾期清单（进门户待办） */
    private List<TaskVo> expiringList = new ArrayList<>();
    /** 逐月分布 */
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

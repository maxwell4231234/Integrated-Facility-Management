package com.company.pm.training.dto.query;

import lombok.Data;

import java.time.LocalDate;

/**
 * 计划实施统计（trn_record 按 plan_id 聚合），供列表与完成率使用。
 */
@Data
public class PlanStat {

    private Long planId;
    /** 实施次数 */
    private Integer cnt;
    /** 最近一次实施日期 */
    private LocalDate lastDate;
    /** 累计参训人次 */
    private Integer attendeeTotal;
}

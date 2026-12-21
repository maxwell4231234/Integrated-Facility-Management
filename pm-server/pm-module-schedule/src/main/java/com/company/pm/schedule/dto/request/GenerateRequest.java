package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/** 自动排班 / 重排入参。 */
@Data
public class GenerateRequest {
    private Integer year;
    private Integer month;
    /** 以某个版本为来源（默认取当月最新版本：优先草稿，其次已发布） */
    private Long planId;
    /** FULL 全量（保留锁定，重排其余）/ INCREMENTAL 增量（保留全部已有，只补空缺）/ PARTIAL 局部重排 */
    private String mode = "FULL";
    /** PARTIAL 时指定重排范围；不传 = 整月 */
    private LocalDate scopeFrom;
    private LocalDate scopeTo;
    private List<Long> teamIds;
    private List<Long> positionIds;
    private List<Long> personIds;
    /** BALANCE 均衡优先 / FAIR 公平优先 / PRESERVE 尽量不变 / COMPACT 连续优先 */
    private String strategy = "BALANCE";
    private String name;
    private String remark;
    /** 覆盖软约束权重（不传用 sch_config） */
    private Integer weightFairness;
    private Integer weightPreference;
    private Integer weightContinuity;
    private Integer weightOvertime;
    private Integer weightNightRest;
    private Integer timeLimitSeconds;
    private Long seed;
}

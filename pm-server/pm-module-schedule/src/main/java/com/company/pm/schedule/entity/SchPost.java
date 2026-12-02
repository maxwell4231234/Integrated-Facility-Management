package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 排班岗位（sch_post）：决定谁参与排班、按什么节奏休息。
 *
 * 每天要几个人不在这里，看 sch_demand（岗位 × 班次 × 星期）；
 * required_count 只是「编制人数」，用于和需求人天做对比提示。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_post")
public class SchPost extends BaseEntity {

    private String name;
    /** 编制人数，仅作参考与缺口提示 */
    private Integer requiredCount;
    /** 1 参与排班 / 0 不参与 */
    private Integer schedulable;

    /** CYCLE 上X休Y轮转 / MONTH_REST 月休N天 / WEEKEND 固定星期休 */
    private String ruleType;
    private Integer cycleWork;
    private Integer cycleRest;
    private Integer monthRest;
    /** 固定休息的星期，1=周一 … 7=周日，逗号分隔 */
    private String restWeekdays;

    private Integer sortNo;
    private Integer active;
    private String remark;
}

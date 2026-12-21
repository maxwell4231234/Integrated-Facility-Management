package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_rest_rule")
public class SchRestRule extends BaseEntity {
    private String scope;
    private Long scopeId;
    private Integer maxShiftsPerDay;
    private Integer maxWeeklyHours;
    private Integer maxWeeklyDays;
    private Integer maxContinuousDays;
    private Integer minRestHours;
    private Integer nightRest;
    private Integer maxNightStreak;
    private Integer holidayWorkAllowed;
    private String fixedRestWeekdays;
    private Integer allowSwap;
    private Integer allowConsecutive;
    private String hardCodes;
    private String remark;
}

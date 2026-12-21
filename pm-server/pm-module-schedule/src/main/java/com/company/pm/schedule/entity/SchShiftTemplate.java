package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_shift_template")
public class SchShiftTemplate extends BaseEntity {
    private String name;
    private String shortName;
    private String startTime;
    private String endTime;
    private Integer crossDay;
    private Integer night;
    private BigDecimal durationHours;
    private String segments;
    private String color;
    private Integer sortNo;
    private Integer active;
    private String remark;
}

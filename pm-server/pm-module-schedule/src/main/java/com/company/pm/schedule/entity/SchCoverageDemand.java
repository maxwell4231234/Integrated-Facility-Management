package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_coverage_demand")
public class SchCoverageDemand extends BaseEntity {
    private String name;
    private Long positionId;
    private Long shiftTemplateId;
    private String startTime;
    private String endTime;
    private Integer minCount;
    private Integer maxCount;
    private Integer priority;
    private Integer allowOverstaff;
    private String templateType;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String weekdays;
    private LocalDate dateFrom;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate dateTo;
    private Integer active;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}

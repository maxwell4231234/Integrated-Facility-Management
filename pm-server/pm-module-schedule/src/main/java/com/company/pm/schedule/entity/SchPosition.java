package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_position")
public class SchPosition extends BaseEntity {
    private String name;
    private Long teamId;
    private Integer headcount;
    private Integer schedulable;
    private Integer requireCert;
    private Long qualificationId;
    private Integer allowMultiPosition;
    private Integer maxNightStreak;
    private Integer minRestHours;
    private Integer sortNo;
    private Integer active;
    private String remark;
}

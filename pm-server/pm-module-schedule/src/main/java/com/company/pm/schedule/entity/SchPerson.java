package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_person")
public class SchPerson extends BaseEntity {
    private String name;
    private String staffNo;
    private String phone;
    private Long teamId;
    private Long primaryPositionId;
    private String employmentStatus;
    private LocalDate hireDate;
    private Integer allowNight;
    private Long preferredShiftId;
    private Integer holidayWork;
    private Integer maxWeeklyHours;
    private Integer maxContinuousDays;
    private Integer minRestHours;
    private Long userId;
    private Integer sortNo;
    private Integer active;
    private String remark;
}

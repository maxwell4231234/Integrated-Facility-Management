package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_holiday")
public class SchHoliday extends BaseEntity {
    private LocalDate holidayDate;
    private String name;
    private String holidayType;
    private String remark;
}

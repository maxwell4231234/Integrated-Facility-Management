package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_assignment")
public class SchAssignment extends BaseEntity {
    private Long planId;
    private LocalDate workDate;
    private Long positionId;
    private Long shiftId;
    private Long personId;
    private String startTime;
    private String endTime;
    private String status;
    private String source;
    private Integer locked;
    private Integer confirmed;
    private LocalDateTime confirmedAt;
    private String remark;
}

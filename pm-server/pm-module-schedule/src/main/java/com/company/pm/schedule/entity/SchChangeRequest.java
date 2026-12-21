package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_change_request")
public class SchChangeRequest extends BaseEntity {
    private String changeType;
    private String targetType;
    private Long targetId;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private String description;
    private String status;
    private String impactJson;
    private Long resultPlanId;
    private Long handledBy;
    private LocalDateTime handledAt;
    private String remark;
}

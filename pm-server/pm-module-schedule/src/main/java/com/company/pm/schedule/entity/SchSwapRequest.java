package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_swap_request")
public class SchSwapRequest extends BaseEntity {
    private Long requesterPersonId;
    private Long originAssignmentId;
    private LocalDate originDate;
    private Long originShiftId;
    private Long originPositionId;
    private Long targetPersonId;
    private LocalDate targetDate;
    private Long targetShiftId;
    private String swapType;
    private String reason;
    private String status;
    private String validationJson;
    private Long approverId;
    private LocalDateTime approvedAt;
    private String approveRemark;
    private Long planId;
    private Long resultPlanId;
}

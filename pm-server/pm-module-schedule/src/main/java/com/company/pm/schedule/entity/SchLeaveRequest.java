package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_leave_request")
public class SchLeaveRequest extends BaseEntity {
    private Long personId;
    private String leaveType;
    private LocalDate startDate;
    private LocalDate endDate;
    private String startTime;
    private String endTime;
    private String reason;
    private String status;
    private Long approverId;
    private LocalDateTime approvedAt;
    private String approveRemark;
    private String attachment;
}

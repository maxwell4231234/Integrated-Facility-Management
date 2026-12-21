package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;

/** 请假申请 / 修改。 */
@Data
public class LeaveSaveRequest {
    /** 管理员代提交必填；员工自助提交忽略此值，取当前账号关联人员 */
    private Long personId;
    private String leaveType;
    private LocalDate startDate;
    private LocalDate endDate;
    private String startTime;
    private String endTime;
    private String reason;
    private String attachment;
}

package com.company.pm.schedule.dto.request;

import lombok.Data;

/** 通用审批入参：approved=true 批准，false 驳回。 */
@Data
public class ApprovalRequest {
    private Boolean approved;
    private String remark;
}

package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;

/** 调班 / 替班 / 单向调整申请（同一结构用于预览校验与提交）。 */
@Data
public class SwapCreateRequest {
    private String swapType = "SWAP";
    /** 发起人：管理员代提交可传；员工自助忽略，取当前账号关联人员 */
    private Long requesterPersonId;
    private Long originAssignmentId;
    private LocalDate originDate;
    private Long originShiftId;
    private Long targetPersonId;
    private LocalDate targetDate;
    private Long targetShiftId;
    private String reason;
}

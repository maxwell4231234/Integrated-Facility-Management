package com.company.pm.supplier.dto.request;

import lombok.Data;

/**
 * 准入状态流转入参。
 * 原因必填：黑名单、暂停这类决定半年后没人记得为什么，必须留在日志里。
 */
@Data
public class StatusChangeRequest {

    /** PENDING / QUALIFIED / SUSPENDED / BLACKLIST */
    private String toStatus;
    /** 变更原因，落 sup_status_log.reason */
    private String reason;
}

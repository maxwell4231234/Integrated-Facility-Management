package com.company.pm.supplier.dto.vo;

import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.entity.SupStatusLog;
import lombok.Data;

import java.time.LocalDateTime;

/** 状态流转历史行，前端时间线用 */
@Data
public class StatusLogVo {

    private Long id;
    private Long supplierId;
    private String fromStatus;
    private String fromStatusLabel;
    private String toStatus;
    private String toStatusLabel;
    private String reason;
    private Long operatorId;
    /** 操作人姓名快照；改过名的用户，历史记录仍显示当时的名字 */
    private String operatorName;
    private LocalDateTime createdAt;

    public static StatusLogVo of(SupStatusLog l) {
        StatusLogVo v = new StatusLogVo();
        v.id = l.getId();
        v.supplierId = l.getSupplierId();
        v.fromStatus = l.getFromStatus();
        v.fromStatusLabel = l.getFromStatus() == null ? "—" : SupConstants.statusLabel(l.getFromStatus());
        v.toStatus = l.getToStatus();
        v.toStatusLabel = SupConstants.statusLabel(l.getToStatus());
        v.reason = l.getReason();
        v.operatorId = l.getOperatorId();
        v.operatorName = l.getOperatorName();
        v.createdAt = l.getCreatedAt();
        return v;
    }
}

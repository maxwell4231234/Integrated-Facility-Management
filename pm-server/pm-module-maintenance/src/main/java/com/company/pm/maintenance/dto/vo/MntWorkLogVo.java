package com.company.pm.maintenance.dto.vo;

import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.entity.MntWorkLog;
import lombok.Data;

import java.time.LocalDateTime;

/** 作业操作日志（只读，时间线展示） */
@Data
public class MntWorkLogVo {

    private Long id;
    private Long workId;
    private String action;
    private String actionLabel;
    private String fromStatus;
    private String fromStatusLabel;
    private String toStatus;
    private String toStatusLabel;
    private String note;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createdAt;

    public static MntWorkLogVo of(MntWorkLog l) {
        MntWorkLogVo v = new MntWorkLogVo();
        v.id = l.getId();
        v.workId = l.getWorkId();
        v.action = l.getAction();
        v.actionLabel = MntConstants.workActionLabel(l.getAction());
        v.fromStatus = l.getFromStatus();
        v.toStatus = l.getToStatus();
        v.fromStatusLabel = l.getFromStatus() == null ? null : MntConstants.statusLabel(l.getFromStatus());
        v.toStatusLabel = l.getToStatus() == null ? null : MntConstants.statusLabel(l.getToStatus());
        v.note = l.getNote();
        v.operatorId = l.getOperatorId();
        v.operatorName = l.getOperatorName();
        v.createdAt = l.getCreatedAt();
        return v;
    }
}

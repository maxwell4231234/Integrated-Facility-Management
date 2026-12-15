package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsIssueLog;
import lombok.Data;

import java.time.LocalDateTime;

/** 异常处理日志（时间轴一项） */
@Data
public class InsIssueLogVo {

    private Long id;
    private Long issueId;
    /** CREATE / ACK / START / RESOLVE / CLOSE / REJECT / CANCEL / ESCALATE */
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

    public static InsIssueLogVo of(InsIssueLog l) {
        InsIssueLogVo v = new InsIssueLogVo();
        v.id = l.getId();
        v.issueId = l.getIssueId();
        v.action = l.getAction();
        v.actionLabel = InsConstants.issueActionLabel(l.getAction());
        v.fromStatus = l.getFromStatus();
        v.fromStatusLabel = l.getFromStatus() == null ? null : InsConstants.issueStatusLabel(l.getFromStatus());
        v.toStatus = l.getToStatus();
        v.toStatusLabel = l.getToStatus() == null ? null : InsConstants.issueStatusLabel(l.getToStatus());
        v.note = l.getNote();
        v.operatorId = l.getOperatorId();
        v.operatorName = l.getOperatorName();
        v.createdAt = l.getCreatedAt();
        return v;
    }
}

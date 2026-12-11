package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsTaskLog;
import lombok.Data;

import java.time.LocalDateTime;

/** 任务操作轨迹（只读） */
@Data
public class InsTaskLogVo {

    private Long id;
    private String action;
    private String actionLabel;
    private String fromStatus;
    private String toStatus;
    /** 状态中文，前端不用再查字典（轨迹里一列并排展示，靠字典会多一次请求） */
    private String fromStatusLabel;
    private String toStatusLabel;
    private String note;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createdAt;

    public static InsTaskLogVo of(InsTaskLog l) {
        InsTaskLogVo v = new InsTaskLogVo();
        v.id = l.getId();
        v.action = l.getAction();
        v.actionLabel = InsConstants.taskActionLabel(l.getAction());
        v.fromStatus = l.getFromStatus();
        v.toStatus = l.getToStatus();
        v.fromStatusLabel = l.getFromStatus() == null ? null : InsConstants.taskStatusLabel(l.getFromStatus());
        v.toStatusLabel = l.getToStatus() == null ? null : InsConstants.taskStatusLabel(l.getToStatus());
        v.note = l.getNote();
        v.operatorId = l.getOperatorId();
        v.operatorName = l.getOperatorName();
        v.createdAt = l.getCreatedAt();
        return v;
    }
}

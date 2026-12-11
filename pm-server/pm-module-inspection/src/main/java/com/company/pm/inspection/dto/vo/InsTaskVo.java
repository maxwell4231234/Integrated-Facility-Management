package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsTask;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 任务列表行 / 详情 */
@Data
public class InsTaskVo {

    private Long id;
    private String taskNo;
    private Long planId;
    /** 计划名，手工任务为空 */
    private String planName;

    private LocalDate bizDate;
    private Integer slot;

    private String targetType;
    private Long targetId;
    private String targetName;

    private Long tplVerId;
    private LocalDateTime windowStartAt;
    private LocalDateTime windowEndAt;

    private String assigneeType;
    private String assigneeTypeLabel;
    private Long assigneeId;
    private Long assigneeGroupId;
    private String assigneeName;
    /** 认领/转派都解析不出人时为 true，前端显示「待认领」 */
    private Boolean unassigned;

    private String status;
    private String statusLabel;
    private String source;
    private String sourceLabel;

    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer lateFlag;
    private String voidReason;
    private String voidReasonLabel;

    /** 仅详情返回：操作轨迹（列表不带，省带宽） */
    private List<InsTaskLogVo> logs;

    public static InsTaskVo of(InsTask t) {
        InsTaskVo v = new InsTaskVo();
        v.id = t.getId();
        v.taskNo = t.getTaskNo();
        v.planId = t.getPlanId();
        v.bizDate = t.getBizDate();
        v.slot = t.getSlot();
        v.targetType = t.getTargetType();
        v.targetId = t.getTargetId();
        v.targetName = t.getTargetName();
        v.tplVerId = t.getTplVerId();
        v.windowStartAt = t.getWindowStartAt();
        v.windowEndAt = t.getWindowEndAt();
        v.assigneeType = t.getAssigneeType();
        v.assigneeTypeLabel = t.getAssigneeType() == null
                ? null : InsConstants.assigneeTypeLabel(t.getAssigneeType());
        v.assigneeId = t.getAssigneeId();
        v.assigneeGroupId = t.getAssigneeGroupId();
        v.assigneeName = t.getAssigneeName();
        v.unassigned = t.getAssigneeId() == null && t.getAssigneeGroupId() == null;
        v.status = t.getStatus();
        v.statusLabel = InsConstants.taskStatusLabel(t.getStatus());
        v.source = t.getSource();
        v.sourceLabel = InsConstants.taskSourceLabel(t.getSource());
        v.startedAt = t.getStartedAt();
        v.finishedAt = t.getFinishedAt();
        v.lateFlag = t.getLateFlag();
        v.voidReason = t.getVoidReason();
        v.voidReasonLabel = t.getVoidReason() == null
                ? null : InsConstants.voidReasonLabel(t.getVoidReason());
        return v;
    }
}

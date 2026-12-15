package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsIssue;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 点检异常单（列表 / 详情） */
@Data
public class InsIssueVo {

    private Long id;
    /** YC-yyyyMMdd-0001 */
    private String issueNo;
    /** RECORD / TIMEOUT / CONSECUTIVE / MANUAL */
    private String source;
    private String sourceLabel;
    /** 来源主键（RECORD 时为记录明细 id） */
    private Long sourceId;
    private Long taskId;
    /** 任务号（列表/详情带出，便于从异常跳回记录） */
    private String taskNo;
    private String targetType;
    private Long targetId;
    private String targetName;
    private String title;
    private String description;
    /** LOW / MEDIUM / HIGH / URGENT */
    private String level;
    private String levelLabel;
    /** OPEN / ACK / PROCESSING / RESOLVED / CLOSED / CANCELLED */
    private String status;
    private String statusLabel;
    private Long assigneeId;
    private String assigneeName;
    /** 要求完成时间 */
    private LocalDateTime deadline;
    private LocalDateTime ackAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime closedAt;
    private String closeNote;
    /** 超期升级打标时间（P0 只打标不发通知） */
    private LocalDateTime escalatedAt;
    private LocalDateTime createdAt;
    /** 是否已超期未关闭（前端标红用：有 deadline、未到终态、当前时间已过 deadline） */
    private Boolean overdue;

    /** 处理日志（详情才有，按时间正序） */
    private List<InsIssueLogVo> logs;

    public static InsIssueVo of(InsIssue i) {
        InsIssueVo v = new InsIssueVo();
        v.id = i.getId();
        v.issueNo = i.getIssueNo();
        v.source = i.getSource();
        v.sourceLabel = InsConstants.issueSourceLabel(i.getSource());
        v.sourceId = i.getSourceId();
        v.taskId = i.getTaskId();
        v.targetType = i.getTargetType();
        v.targetId = i.getTargetId();
        v.targetName = i.getTargetName();
        v.title = i.getTitle();
        v.description = i.getDescription();
        v.level = i.getLevel();
        v.levelLabel = InsConstants.levelLabel(i.getLevel());
        v.status = i.getStatus();
        v.statusLabel = InsConstants.issueStatusLabel(i.getStatus());
        v.assigneeId = i.getAssigneeId();
        v.assigneeName = i.getAssigneeName();
        v.deadline = i.getDeadline();
        v.ackAt = i.getAckAt();
        v.resolvedAt = i.getResolvedAt();
        v.closedAt = i.getClosedAt();
        v.closeNote = i.getCloseNote();
        v.escalatedAt = i.getEscalatedAt();
        v.createdAt = i.getCreatedAt();
        v.overdue = i.getDeadline() != null
                && !InsConstants.ISSUE_CLOSED.equals(i.getStatus())
                && !InsConstants.ISSUE_CANCELLED.equals(i.getStatus())
                && LocalDateTime.now().isAfter(i.getDeadline());
        return v;
    }
}

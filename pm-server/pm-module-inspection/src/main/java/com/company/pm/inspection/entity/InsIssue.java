package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 点检异常单（ins_issue）。一个 NG 明细一张单（source=RECORD），
 * 也接受超时/连续异常/人工上报。预警只是规则触发的通知，不建第二套业务表。
 * escalated_at 由 InsIssueJob 打标，P0 只打标不发通知。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_issue")
public class InsIssue extends BaseEntity {

    /** YC-yyyyMMdd-0001 */
    private String issueNo;
    /** RECORD / TIMEOUT / CONSECUTIVE / MANUAL */
    private String source;
    /** 记录明细 id 等来源主键 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long sourceId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long taskId;
    private String targetType;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long targetId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String targetName;
    private String title;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String description;
    /** LOW / MEDIUM / HIGH / URGENT */
    private String level;
    /** OPEN / ACK / PROCESSING / RESOLVED / CLOSED / CANCELLED */
    private String status;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long assigneeId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String assigneeName;
    /** 要求完成时间 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime deadline;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime ackAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime resolvedAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime closedAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String closeNote;
    /** P1 升级通知打标 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime escalatedAt;
}

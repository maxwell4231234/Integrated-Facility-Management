package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 点检任务（ins_task）。自动任务靠 uk_ins_task_slot(plan_id, biz_date, slot) 保证幂等：
 * 重复生成只会更新未执行任务的窗口与执行人，DONE / TIMEOUT / VOID 一律不动。
 * 手工任务 plan_id 为空 —— MySQL 唯一索引允许多个 NULL，所以不受该约束。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_task")
public class InsTask extends BaseEntity {

    /** DJ-yyyyMMdd-0001，按天归零 */
    private String taskNo;
    /** 手工任务为空 */
    private Long planId;
    /** 业务日（跨天班取开始日） */
    private LocalDate bizDate;
    /** run_times 下标 */
    private Integer slot;
    private String targetType;
    private Long targetId;
    /** 设备名快照 */
    private String targetName;
    /** 模板版本写死，改版不影响已有任务 */
    private Long tplVerId;
    private LocalDateTime windowStartAt;
    private LocalDateTime windowEndAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String assigneeType;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long assigneeId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long assigneeGroupId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String assigneeName;
    /** PENDING / IN_PROGRESS / DONE / TIMEOUT / VOID */
    private String status;
    /** AUTO / MANUAL / SUPPLEMENT / CORRECT */
    private String source;
    /** 纠错任务指向被纠正的任务 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long correctOfTaskId;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    /** 1 超出窗口但仍在延后期内完成 */
    private Integer lateFlag;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String voidReason;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long voidBy;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime voidAt;
}

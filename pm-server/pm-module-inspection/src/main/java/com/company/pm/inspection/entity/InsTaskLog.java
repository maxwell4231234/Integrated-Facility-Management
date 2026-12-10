package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 任务操作日志（ins_task_log）。只增不改，故不继承 BaseEntity。
 * CREATE / CLAIM / TRANSFER / VOID / START / SUBMIT / TIMEOUT / RELEASE 每个动作一条。
 * 方案稿把这个时间字段叫 at，落库用 created_at 跟其余日志表保持一致。
 */
@Data
@TableName("ins_task_log")
public class InsTaskLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    /** CREATE / CLAIM / TRANSFER / VOID / START / SUBMIT / TIMEOUT / RELEASE */
    private String action;
    private String fromStatus;
    private String toStatus;
    /** 转派原因、作废原因等 */
    private String note;
    private Long operatorId;
    /** 操作人姓名快照 */
    private String operatorName;
    private LocalDateTime createdAt;
}

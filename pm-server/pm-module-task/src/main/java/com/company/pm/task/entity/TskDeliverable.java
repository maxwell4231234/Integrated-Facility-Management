package com.company.pm.task.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 交付物（tsk_deliverable）—— 一个任务 N 份，一份交付物一份附件。
 * 状态：PENDING 待提交 / SUBMITTED 已提交 / ACCEPTED 已验收 / REJECTED 不合格。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tsk_deliverable")
public class TskDeliverable extends BaseEntity {

    private Long taskId;
    /** 交付物名称，必填 */
    private String name;
    /** 类型，字典 tsk_deliverable_type */
    private String deliverableType;
    /** 是否必备（1=必备，参与完整性判定） */
    private Integer requiredFlag;
    /** 状态 */
    private String status;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private String md5;
    private String submittedBy;
    private LocalDateTime submittedAt;
    private String acceptBy;
    private LocalDateTime acceptAt;
    private String remark;
}

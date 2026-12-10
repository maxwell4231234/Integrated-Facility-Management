package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 异常处理日志（ins_issue_log）。只增不改，时间字段同上用 created_at。
 */
@Data
@TableName("ins_issue_log")
public class InsIssueLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long issueId;
    /** ACK / START / RESOLVE / CLOSE / REJECT / CANCEL */
    private String action;
    private String fromStatus;
    private String toStatus;
    private String note;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createdAt;
}

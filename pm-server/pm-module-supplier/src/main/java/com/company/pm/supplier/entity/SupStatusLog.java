package com.company.pm.supplier.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 供应商准入状态流转记录（sup_status_log）。
 * 日志类表：只增不改，故不继承 BaseEntity（无软删除、无乐观锁、无 updated 字段）。
 */
@Data
@TableName("sup_status_log")
public class SupStatusLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long supplierId;
    private String fromStatus;
    private String toStatus;
    private String reason;
    private Long operatorId;
    private LocalDateTime createdAt;
}

package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 数据库任务锁：保证定时任务在多实例/重入场景下只跑一次。
 */
@Data
@TableName("sys_job_lock")
public class SysJobLock {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String jobName;
    private LocalDateTime lockedUntil;
    private String lockedBy;
}

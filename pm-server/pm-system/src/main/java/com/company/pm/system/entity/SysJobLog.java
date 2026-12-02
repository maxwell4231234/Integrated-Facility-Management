package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_job_log")
public class SysJobLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String jobName;
    /** cron / startup / manual */
    private String triggerType;
    /** RUNNING / SUCCESS / FAILED / SKIPPED */
    private String status;
    private String message;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}

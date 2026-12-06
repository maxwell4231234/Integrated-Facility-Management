package com.company.pm.task.dto.request;

import lombok.Data;

/**
 * 进度回退入参（需管理密码）。已完成任务回退到 100% 以下自动回「进行中」。
 */
@Data
public class ProgressRollbackRequest {

    private Integer progress;
    private String reason;
}

package com.company.pm.task.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 进度记录展示对象。
 */
@Data
public class ProgressVo {

    private Long id;
    private Long taskId;
    private Integer progress;
    private LocalDate reportDate;
    private String note;
    private String photoPaths;
    private String submittedBy;
    private Integer rollbackFlag;
    private String rollbackReason;
    private LocalDateTime createdAt;
}

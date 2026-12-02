package com.company.pm.project.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Data
public class ProgressVo {

    private Long id;
    private Long projectId;
    private LocalDate reportDate;
    private Integer progress;
    private String note;
    private String submittedBy;
    /** 1 = 进度回退 */
    private Integer rollbackFlag;
    private String rollbackReason;
    private String createdAt;

    /** 现场照片（可直接拼 /api 前缀预览） */
    private List<String> photos = new ArrayList<>();
}

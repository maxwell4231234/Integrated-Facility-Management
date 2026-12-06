package com.company.pm.task.dto.request;

import lombok.Data;

import java.time.LocalDate;

/**
 * 进度上报入参。进度只能递增，到 100% 自动完成。
 */
@Data
public class ProgressRequest {

    private Integer progress;
    private LocalDate reportDate;
    private String note;
    /** 现场照片相对路径，逗号分隔（一期可选，可空） */
    private String photoPaths;
}

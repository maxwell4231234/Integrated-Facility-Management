package com.company.pm.project.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** 进度上报：只能递增（>= 当前进度），回退请走 ProgressAdjustRequest */
@Data
public class ProgressReportRequest {

    @NotNull(message = "请填写上报日期")
    private LocalDate reportDate;

    @NotNull(message = "请填写进度")
    @Min(value = 0, message = "进度不能小于 0")
    @Max(value = 100, message = "进度不能大于 100")
    private Integer progress;

    @Size(max = 1000, message = "进度说明最多 1000 字")
    private String note;

    /** 本次新增的照片相对路径（前端先走上传接口拿到 relPath 再带上） */
    private java.util.List<String> photoPaths;

    @Size(max = 64)
    private String submittedBy;
}

package com.company.pm.project.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 进度回退调整：允许把进度改小（或修正上报错误）。
 * 必须过管理密码（接口上 @RequireManagePassword），且原因必填，落库时 rollbackFlag=1 留痕。
 */
@Data
public class ProgressAdjustRequest {

    @NotNull(message = "请填写调整后的进度")
    @Min(value = 0, message = "进度不能小于 0")
    @Max(value = 100, message = "进度不能大于 100")
    private Integer progress;

    @NotBlank(message = "请填写回退原因")
    @Size(max = 500, message = "回退原因最多 500 字")
    private String reason;

    private LocalDate reportDate;
}

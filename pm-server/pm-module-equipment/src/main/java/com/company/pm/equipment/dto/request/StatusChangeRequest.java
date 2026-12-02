package com.company.pm.equipment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** 设备状态变更：原因必填，报废时补报废日期 */
@Data
public class StatusChangeRequest {

    @NotBlank(message = "新状态不能为空")
    private String status;

    @NotBlank(message = "请填写变更原因")
    @Size(max = 500, message = "原因不能超过 500 字")
    private String reason;

    /** 报废时必填，留空按今天 */
    private LocalDate scrapDate;
}

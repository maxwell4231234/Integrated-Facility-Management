package com.company.pm.contract.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class TerminateRequest {

    @NotBlank(message = "终止原因不能为空")
    @Size(max = 500)
    private String reason;

    /** 终止日期，默认今天 */
    private LocalDate terminateDate;
}

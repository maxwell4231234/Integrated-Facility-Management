package com.company.pm.doc.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ObsoleteRequest {

    @NotBlank(message = "请填写作废原因")
    @Size(max = 200, message = "作废原因最多 200 字")
    private String reason;
}

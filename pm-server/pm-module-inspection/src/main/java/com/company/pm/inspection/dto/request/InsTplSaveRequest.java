package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 模板保存：只改壳（编码 / 名称 / 备注），内容在版本里 */
@Data
public class InsTplSaveRequest {

    @Size(max = 32, message = "模板编码不能超过 32 字")
    private String code;

    @NotBlank(message = "模板名称不能为空")
    @Size(max = 100, message = "模板名称不能超过 100 字")
    private String name;

    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;
}

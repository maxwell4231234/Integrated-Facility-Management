package com.company.pm.doc.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 新建 / 编辑文件类别（code 由后端生成，不可改） */
@Data
public class DocCategorySaveRequest {

    @NotBlank(message = "类别名称不能为空")
    @Size(max = 32, message = "类别名称最多 32 字")
    private String name;

    private Integer sortNo;

    /** 1 启用 / 0 停用；不传按启用 */
    private Integer active;

    @Size(max = 500, message = "备注最多 500 字")
    private String remark;
}

package com.company.pm.doc.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 新建 / 重命名 / 编辑文件夹 */
@Data
public class DocFolderSaveRequest {

    @NotBlank(message = "文件夹名称不能为空")
    @Size(max = 50, message = "文件夹名称最多 50 字")
    private String name;

    /** 上级文件夹 id，根为 0（编辑/重命名时忽略） */
    private Long parentId;

    private Integer sortNo;

    @Size(max = 500, message = "备注最多 500 字")
    private String remark;
}

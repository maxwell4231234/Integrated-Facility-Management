package com.company.pm.doc.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class DocSaveRequest {

    /** 留空则由后端按「ZY-年-三位序号」自动生成 */
    @Size(max = 64, message = "文件编号不能超过 64 个字符")
    private String fileNo;

    @NotBlank(message = "文件名称不能为空")
    @Size(max = 200, message = "文件名称最多 200 字")
    private String name;

    /** GUIDE / RULE / EMERGENCY */
    @NotBlank(message = "请选择文件类别")
    private String category;

    @Size(max = 200, message = "适用岗位最多 200 字")
    private String applyPost;

    @Size(max = 64)
    private String author;

    @Size(max = 64)
    private String reviewer;

    @Size(max = 500)
    private String remark;
}

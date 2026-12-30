package com.company.pm.doc.dto.request;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/** 批量移动文件到目标文件夹 */
@Data
public class DocFileMoveRequest {

    @NotEmpty(message = "请选择要移动的文件")
    private List<Long> ids;

    /** 目标文件夹 id，0 = 根目录；不传按 0 处理 */
    private Long folderId;
}

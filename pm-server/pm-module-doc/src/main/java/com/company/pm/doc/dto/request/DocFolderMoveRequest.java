package com.company.pm.doc.dto.request;

import lombok.Data;

/** 移动文件夹到新父级 */
@Data
public class DocFolderMoveRequest {

    /** 目标上级文件夹 id，根为 0（不传按 0 处理） */
    private Long parentId;
}

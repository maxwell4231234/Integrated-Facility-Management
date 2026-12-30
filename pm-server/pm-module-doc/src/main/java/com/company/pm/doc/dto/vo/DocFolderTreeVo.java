package com.company.pm.doc.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 文件管理-文件夹树（含「全部文件」「根目录」计数，供左侧树 badge 用） */
@Data
public class DocFolderTreeVo {

    /** 全部未作废文件数（= 根目录 + 所有文件夹） */
    private long allCount;
    /** 根目录（folder_id = 0）未作废文件数 */
    private long rootCount;
    /** 文件夹树（按 sort_no, id 排序） */
    private List<DocFolderNodeVo> folders = new ArrayList<>();
}

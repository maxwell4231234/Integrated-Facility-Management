package com.company.pm.doc.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 文件管理-文件夹树节点 */
@Data
public class DocFolderNodeVo {

    private Long id;
    private Long parentId;
    private String name;
    private String path;
    private Integer depth;
    private Integer sortNo;
    private String remark;
    /** 直系（本文件夹下，不含子文件夹）未作废文件数 */
    private Long fileCount;
    /** 含子文件夹的未作废文件数 */
    private Long totalCount;
    private List<DocFolderNodeVo> children = new ArrayList<>();
}

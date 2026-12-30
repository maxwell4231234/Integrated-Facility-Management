package com.company.pm.doc.dto.vo;

import lombok.Data;

/** 文件类别（管理弹窗用，含停用与引用数） */
@Data
public class DocCategoryVo {

    private Long id;
    private String code;
    private String name;
    private Integer sortNo;
    private Integer active;
    private String remark;
    /** 引用该类别（未删除，含已作废）的文件数 */
    private Long usedCount;
}

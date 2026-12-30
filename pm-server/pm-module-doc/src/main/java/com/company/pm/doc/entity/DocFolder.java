package com.company.pm.doc.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文件管理-文件夹。
 * parent_id 根为 0；path 物化路径（1/4/9，同 eqp_location）；depth 根=1，最大 5 级。
 * 删除只做逻辑删除，且仅允许删空文件夹（无子文件夹、无文件）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("doc_folder")
public class DocFolder extends BaseEntity {

    private Long parentId;
    private String name;
    /** 物化路径，如 1/4/9 */
    private String path;
    /** 层级，根=1 */
    private Integer depth;
    private Integer sortNo;
    private String remark;
}

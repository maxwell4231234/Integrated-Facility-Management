package com.company.pm.doc.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文件管理-文件类别（可自定义）。
 * 内置 GUIDE/RULE/EMERGENCY 沿用旧编码，旧 doc_file.category 零迁移；
 * 新增类别编码由后端自动生成 CAT-%04d。code 有唯一键、不复用；name 同名校验在服务层。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("doc_category")
public class DocCategory extends BaseEntity {

    private String code;
    private String name;
    private Integer sortNo;
    /** 1 启用 / 0 停用（停用不可新选，历史文件仍显示） */
    private Integer active;
    private String remark;
}

package com.company.pm.doc.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 作业文件台账。
 * versionNo / currentPath / currentName / currentSize 是冗余字段，永远等于最新一版 doc_version，
 * 由 Service 在「上传版本」时回写；历史版本只在 doc_version 表里按 version_no 追溯。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("doc_file")
public class DocFile extends BaseEntity {

    private String fileNo;
    private String name;

    /** GUIDE / RULE / EMERGENCY */
    private String category;

    /** 适用岗位，多个用顿号分隔（与排班岗位名称对应） */
    private String applyPost;

    /** 当前版本号，0 表示还没上传过文件 */
    private Integer versionNo;

    private LocalDate publishDate;
    private LocalDate effectiveDate;

    private String author;
    private String reviewer;

    /** DRAFT / ACTIVE / OBSOLETE */
    private String status;

    /** 当前版本文件（列名避开 H2 保留字 CURRENT_PATH） */
    private String verPath;
    private String verName;
    private Long verSize;

    private String remark;
}

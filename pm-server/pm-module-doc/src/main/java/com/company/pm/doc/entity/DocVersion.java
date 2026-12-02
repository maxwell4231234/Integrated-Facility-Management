package com.company.pm.doc.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 作业文件版本。同一文件 version_no 从 1 递增，(file_id, version_no) 唯一。
 * 不做单版本删除：历史版本是「可追溯到哪一版」的依据，只有删整份文件时才连带清理。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("doc_version")
public class DocVersion extends BaseEntity {

    private Long fileId;
    private Integer versionNo;

    private String fileName;
    private String filePath;
    private Long fileSize;
    private String md5;

    /** 版本变更说明（本次改了什么） */
    private String changeNote;

    private String uploadedBy;
    private LocalDateTime uploadedAt;
}

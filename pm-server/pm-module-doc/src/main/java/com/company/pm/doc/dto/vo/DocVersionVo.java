package com.company.pm.doc.dto.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DocVersionVo {

    private Long id;
    private Long fileId;
    private Integer versionNo;
    private String versionLabel;

    private String fileName;
    private Long fileSize;
    private String changeNote;
    private String uploadedBy;
    private LocalDateTime uploadedAt;

    /** 是否当前版本（等于 doc_file.version_no） */
    private Boolean current;
    /** 能否在线预览（pdf / 图片 / 可转 PDF 的 Office） */
    private Boolean previewable;
}

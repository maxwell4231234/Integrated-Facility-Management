package com.company.pm.doc.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class DocFileVo {

    private Long id;
    private String fileNo;
    private String name;
    private String category;
    private String categoryLabel;

    /** 所属文件夹，0 = 根目录（未分类） */
    private Long folderId;
    /** 所属文件夹名称（根目录为空） */
    private String folderName;
    /** 所属文件夹全路径 A / B / C（根目录为空） */
    private String folderPath;

    private String applyPost;

    /** 当前版本号（0 = 未上传文件） */
    private Integer versionNo;
    /** V1 / 未上传 */
    private String versionLabel;

    private LocalDate publishDate;
    private LocalDate effectiveDate;
    private String author;
    private String reviewer;
    private String status;
    private String statusLabel;

    private String currentName;
    private Long currentSize;
    private String remark;

    private Boolean hasFile;
    private LocalDateTime updatedAt;

    /** 版本数（列表不返回，详情/版本抽屉用） */
    private Integer versionCount;
}

package com.company.pm.project.dto.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DocVo {

    private Long id;
    private Long projectId;
    private String category;
    private String categoryLabel;
    private String fileName;
    /** 存储相对路径，前端下载/预览用 */
    private String filePath;
    private Long fileSize;
    private Integer requiredFlag;
    private String remark;
    private LocalDateTime createdAt;
}

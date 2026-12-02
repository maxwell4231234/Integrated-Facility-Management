package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AttachVo {

    private Long id;
    private Long workId;
    private String fileName;
    private String fileType;
    private Long fileSize;
    private String sizeLabel;
    private String kind;
    private String kindLabel;
    private LocalDateTime createdAt;
    /** 预览地址（前端 img/iframe 直接用） */
    private String previewUrl;
    private String downloadUrl;

    public static String sizeLabel(Long size) {
        if (size == null || size <= 0) {
            return "-";
        }
        if (size < 1024) {
            return size + " B";
        }
        if (size < 1024 * 1024) {
            return String.format("%.0f KB", size / 1024.0);
        }
        return String.format("%.1f MB", size / 1024.0 / 1024.0);
    }
}

package com.company.pm.task.dto.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 交付物展示对象。
 */
@Data
public class DeliverableVo {

    private Long id;
    private Long taskId;
    private String name;
    private String deliverableType;
    private String deliverableTypeLabel;
    private Integer requiredFlag;
    private String status;
    private String statusLabel;
    private String fileName;
    private Long fileSize;
    private String sizeLabel;
    private String md5;
    private String submittedBy;
    private LocalDateTime submittedAt;
    private String acceptBy;
    private LocalDateTime acceptAt;
    private String remark;
    private Boolean previewable;
    private String previewUrl;
    private String downloadUrl;

    public static String sizeLabel(Long size) {
        if (size == null || size <= 0) {
            return "-";
        }
        if (size < 1024) {
            return size + " B";
        }
        double kb = size / 1024.0;
        if (kb < 1024) {
            return Math.round(kb) + " KB";
        }
        return String.format("%.1f MB", kb / 1024.0);
    }

    public static boolean isImage(String ext) {
        if (ext == null) {
            return false;
        }
        return switch (ext.toLowerCase()) {
            case "jpg", "jpeg", "png", "webp", "gif", "bmp" -> true;
            default -> false;
        };
    }

    public static boolean isOffice(String ext) {
        if (ext == null) {
            return false;
        }
        return switch (ext.toLowerCase()) {
            case "doc", "docx", "xls", "xlsx", "ppt", "pptx" -> true;
            default -> false;
        };
    }
}

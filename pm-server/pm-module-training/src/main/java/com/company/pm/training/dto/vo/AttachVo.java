package com.company.pm.training.dto.vo;

import com.company.pm.training.constant.TrnConstants;
import lombok.Data;

@Data
public class AttachVo {

    private Long id;
    /** PLAN / RECORD */
    private String ownerType;
    private Long ownerId;
    private Long planId;
    private String kind;
    private String kindLabel;
    private String fileName;
    private String fileType;
    private Long fileSize;
    /** 「1.2 MB」 */
    private String sizeLabel;
    /** 图片 / PDF 可直接内联，其余提示下载 */
    private Boolean previewable;
    private String previewUrl;
    private String downloadUrl;

    public static String sizeLabel(Long size) {
        if (size == null || size <= 0) {
            return "-";
        }
        // 小于 1 KB 直接显示字节数，否则 30 字节会显示成「0 KB」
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

    public static String kindLabel(String kind) {
        return TrnConstants.ATTACH_KINDS.getOrDefault(kind, kind == null ? "" : kind);
    }
}

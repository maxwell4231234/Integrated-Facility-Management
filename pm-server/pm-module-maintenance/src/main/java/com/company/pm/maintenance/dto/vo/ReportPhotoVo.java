package com.company.pm.maintenance.dto.vo;

import lombok.Data;

/**
 * 报告照片。前端拿到 {@code url} 后直接当 img src 用。
 */
@Data
public class ReportPhotoVo {

    private Long id;
    private Integer pageNo;
    private Integer slotNo;
    private String fileName;
    /** 相对 attachment-root，前端不直接用，走下载接口 */
    private String filePath;
    private Long fileSize;
    private String md5;
    private String caption;
    /** 下载/预览地址 */
    private String url;
}

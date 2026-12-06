package com.company.pm.maintenance.dto.vo;

import lombok.Data;

/**
 * 报告照片。
 *
 * <p>注意：前端不能把 {@code url} 直接塞进 img src —— 下载接口要 JWT，
 * 而浏览器加载 img 不会带 Authorization 头。前端要走带 token 的 blob 请求拿到
 * objectURL 再显示，详见 api/report.js 的 bundleFileBlob。
 */
@Data
public class ReportPhotoVo {

    private Long id;
    private Integer pageNo;
    private Integer slotNo;
    /** 原始文件名，仅用于展示 */
    private String fileName;
    /** 报告包内的实际文件名，如 photo-01-02.jpg */
    private String bundleName;
    /** 相对 attachment-root，前端不直接用，走下载接口 */
    private String filePath;
    private Long fileSize;
    private String md5;
    private String caption;
    /** 下载/预览地址 */
    private String url;
}

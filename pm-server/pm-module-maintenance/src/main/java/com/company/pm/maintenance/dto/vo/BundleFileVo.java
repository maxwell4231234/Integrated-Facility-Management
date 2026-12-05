package com.company.pm.maintenance.dto.vo;

import lombok.Data;

/**
 * 报告包里的一个文件（照片 / 项目 json / 导出 pdf）。
 */
@Data
public class BundleFileVo {

    /** 文件名，如 report.pdf、photo-01-02.jpg */
    private String fileName;
    /** photo / json / pdf / other */
    private String kind;
    private Long size;
    /** yyyy-MM-dd HH:mm:ss */
    private String modifiedAt;
    /** 下载地址 */
    private String url;
}

package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 维保报告照片索引。
 *
 * <p>历史上照片只存在浏览器 localStorage 里，换设备就丢；现在统一落到报告包目录
 * {@code maintenance/report/{yyyy}/{MM}/R{id}/} 下，本表只是索引，便于按报告查询与回收。
 *
 * <p>(report_id, page_no, slot_no) 唯一：同一格重传就覆盖。照片行物理删除，
 * 逻辑删除会一直占着唯一键。
 *
 * <p>照片说明文字仍存在 {@code mnt_report.photo_pages} 的页结构里，本表的 caption
 * 仅作冗余，避免两处都改。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mnt_report_photo")
public class MntReportPhoto extends BaseEntity {

    private Long reportId;
    /** 照片页序号，从 0 起 */
    private Integer pageNo;
    /** 页内格子序号，从 0 起 */
    private Integer slotNo;
    /** 原始文件名，仅用于展示 */
    private String fileName;
    /** 相对 attachment-root */
    private String filePath;
    private Long fileSize;
    private String md5;
    private String caption;
}

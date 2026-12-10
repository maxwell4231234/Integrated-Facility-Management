package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 记录照片（ins_record_photo）。item_id 为空表示任务级照片（如现场全景）。
 * 文件落在 attachment-root 下，库内只存相对路径；md5 用于去重与完整性校验。
 */
@Data
@TableName("ins_record_photo")
public class InsRecordPhoto {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long recordId;
    /** ins_record_item.id；为空表示任务级照片 */
    private Long itemId;
    /** 相对路径 */
    private String filePath;
    /** 原文件名 */
    private String fileName;
    private String md5;
    private Long fileSize;
    /** 拍摄时间（客户端） */
    private LocalDateTime takenAt;
    /** 水印信息：时间 / 地点 / 设备 */
    private String watermarkJson;
    private Integer sortNo;
    private Long createdBy;
    private LocalDateTime createdAt;
}

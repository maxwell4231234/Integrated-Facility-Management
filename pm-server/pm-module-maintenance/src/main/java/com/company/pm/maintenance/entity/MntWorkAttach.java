package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 作业现场附件（mnt_work_attach）。手机拍照上传，一张照片一条记录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mnt_work_attach")
public class MntWorkAttach extends BaseEntity {

    private Long workId;
    private Long itemId;
    /** 原始文件名 */
    private String fileName;
    /** 相对 attachment-root 的存储路径 */
    private String filePath;
    /** 扩展名 */
    private String fileType;
    private Long fileSize;
    private String md5;
    /** photo 现场照片 / report 维保报告 / other 其他 */
    private String kind;
}

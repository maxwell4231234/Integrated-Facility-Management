package com.company.pm.equipment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 设备附件（eqp_attach）：铭牌照、合格证、说明书、验收单。
 * 物理文件统一走 FileStorageService，本表只存相对路径。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eqp_attach")
public class EqpAttach extends BaseEntity {

    private Long assetId;
    /** PLATE / CERT / MANUAL / ACCEPT / OTHER */
    private String kind;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private String contentType;
    private String remark;
    /** 文件内容 MD5，预览缓存键（历史行可能为空，预览时现算回填） */
    private String md5;
}

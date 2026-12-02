package com.company.pm.training.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 培训附件（trn_attach）—— 计划课件与实施记录材料共用一张表。
 * ownerType=PLAN 时 ownerId 是计划 id；ownerType=RECORD 时是记录 id。
 * planId 冗余存一份，便于按计划一次取全部材料（课件 + 签到表 + 照片）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("trn_attach")
public class TrnAttach extends BaseEntity {

    /** PLAN / RECORD */
    private String ownerType;
    private Long ownerId;
    /** 所属计划，冗余字段 */
    private Long planId;
    /** material 课件 / sign 签到表 / photo 照片 / other 其他 */
    private String kind;
    private String fileName;
    /** 相对存储路径，由 FileStorageService 生成 */
    private String filePath;
    private String fileType;
    private Long fileSize;
    private String md5;
}

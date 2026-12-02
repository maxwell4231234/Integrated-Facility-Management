package com.company.pm.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 施工资料（施工方案 / 隐蔽验收 / 竣工资料 / 图纸 / 其他）。
 * 注意：与 sys_archive_record 的「版本归档」是两回事——这里存的是资料文件本身，
 * 版本归档由 ArchiveService 在每次进度上报时生成，落在 sys_archive_record。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prj_archive")
public class PrjArchive extends BaseEntity {

    private Long projectId;
    /** SCHEME / HIDDEN / COMPLETION / DRAWING / OTHER */
    private String category;
    private String fileName;
    private String filePath;
    private Long fileSize;
    /** 1 = 必备资料类别（由 category 自动判定），列表缺口校验用 */
    private Integer requiredFlag;
    private String remark;
}

package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_archive_record")
public class SysArchiveRecord extends BaseEntity {

    private String module;
    private String objectType;
    private Long objectId;
    private Integer versionNo;
    private String fileName;
    /** 相对 archive-root */
    private String filePath;
    private String md5;
    private Long size;
    private String triggerType;
}

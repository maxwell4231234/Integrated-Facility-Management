package com.company.pm.task.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 进度记录（tsk_progress）—— 进度只增不减，回退需管理密码并落 rollback_flag。
 * 现场照片逗号分隔存 photo_paths，复用文件存储。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tsk_progress")
public class TskProgress extends BaseEntity {

    private Long taskId;
    /** 上报进度 0-100 */
    private Integer progress;
    private LocalDate reportDate;
    private String note;
    /** 现场照片相对路径，逗号分隔 */
    private String photoPaths;
    private String submittedBy;
    /** 是否回退记录（1=进度调整） */
    private Integer rollbackFlag;
    private String rollbackReason;
}

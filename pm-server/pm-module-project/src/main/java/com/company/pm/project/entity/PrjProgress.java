package com.company.pm.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 一次进度上报。
 * 进度只增不减：普通上报必须 >= 项目当前进度；回退走「调整」接口，需管理密码，rollbackFlag=1 并记原因。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prj_progress")
public class PrjProgress extends BaseEntity {

    private Long projectId;
    private LocalDate reportDate;
    /** 上报后进度 0-100 */
    private Integer progress;
    private String note;
    /** 现场照片相对路径，英文逗号分隔 */
    private String photoPaths;
    private String submittedBy;
    /** 1 = 该条是进度回退（需管理密码） */
    private Integer rollbackFlag;
    private String rollbackReason;
}

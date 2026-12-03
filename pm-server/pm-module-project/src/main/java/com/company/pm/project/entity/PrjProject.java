package com.company.pm.project.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 工程台账。
 * progress 是冗余字段：永远等于最近一次 prj_progress.progress，由 Service 回写，便于列表排序与统计。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prj_project")
public class PrjProject extends BaseEntity {

    private String projectNo;
    private String name;

    /** 列名用 project_type 规避关键字 */
    @TableField("project_type")
    private String type;

    private String contractor;
    private String owner;
    private String ownerPhone;
    private BigDecimal amount;

    private LocalDate startDate;
    private LocalDate planEndDate;
    private LocalDate actualEndDate;

    /** 0-100 */
    private Integer progress;

    /** PLANNING / BIDDING / PREPARING / DOING / DONE / ACCEPTED */
    private String status;

    /** 最近一次进度上报日期，列表与「长期未更新」提醒用 */
    private LocalDate lastReportDate;

    private String remark;
}

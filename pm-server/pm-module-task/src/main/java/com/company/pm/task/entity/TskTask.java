package com.company.pm.task.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 工程运维任务（tsk_task）—— 一条任务一张主表。
 * 进度到 100% 自动完成；逾期是实时派生状态（plan_end 已过且非终态），不落库。
 * project_name / eqp_name / item_name 为冗余展示字段，由保存时前端带入，避免跨模块查询。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tsk_task")
public class TskTask extends BaseEntity {

    /** 任务编号，形如 RW-2026-001，唯一、不可复用 */
    private String taskNo;
    /** 任务名称，必填 */
    private String name;
    /** 任务描述 */
    private String description;
    /** 任务类型，字典 tsk_type */
    private String taskType;
    /** 优先级 P0-P3 */
    private String priority;
    /** 责任人（关联 sys_user，可空），用于「我的任务」 */
    private Long ownerUserId;
    /** 责任人姓名/班组，必填（责任人不是系统用户时只填这里） */
    private String ownerName;
    /** 协作人 id 逗号分隔，可空 */
    private String collaborators;
    /** 计划开始日期 */
    private LocalDate planStart;
    /** 计划结束日期，必填，逾期判定依据 */
    private LocalDate planEnd;
    /** 实际开始时间（首次置进行中时写入） */
    private LocalDateTime actualStart;
    /** 实际完成时间（进度到 100% 时写入） */
    private LocalDateTime actualEnd;
    /** 任务进度 0-100 */
    private Integer progress;
    /** 状态：TODO / DOING / DONE / CANCELLED */
    private String status;
    /** 关联工程（可空） */
    private Long projectId;
    private String projectName;
    /** 关联设备（可空） */
    private Long eqpId;
    private String eqpName;
    /** 关联维保项目（可空） */
    private Long itemId;
    private String itemName;
    /** 成果小结 */
    private String resultSummary;
    /** 备注 */
    private String remark;
}

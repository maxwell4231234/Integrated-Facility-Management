package com.company.pm.task.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务展示对象。overdue 为派生字段（plan_end 已过且非终态）。
 * 详情接口额外回填 progressList 与 deliverables。
 */
@Data
public class TaskVo {

    private Long id;
    private String taskNo;
    private String name;
    private String description;
    private String taskType;
    private String taskTypeLabel;
    private String priority;
    private String priorityLabel;
    private Long ownerUserId;
    private String ownerName;
    private String collaborators;
    private LocalDate planStart;
    private LocalDate planEnd;
    private LocalDateTime actualStart;
    private LocalDateTime actualEnd;
    private Integer progress;
    private String status;
    private String statusLabel;
    private Boolean overdue;
    private Long overdueDays;
    private Long projectId;
    private String projectName;
    private Long eqpId;
    private String eqpName;
    private Long itemId;
    private String itemName;
    private String resultSummary;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 交付物总数 */
    private Integer deliverableCount;
    /** 必备交付物未验收的缺口数 */
    private Integer missingCount;

    /** 详情返回 */
    private List<ProgressVo> progressList;
    private List<DeliverableVo> deliverables;
}

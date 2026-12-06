package com.company.pm.task.dto.request;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * 任务新增/编辑入参。task_no 留空自动生成；改起止时间视为变更（controller 层标审计）。
 */
@Data
public class TaskSaveRequest {

    private String taskNo;
    private String name;
    private String description;
    private String taskType;
    private String priority;
    private Long ownerUserId;
    private String ownerName;
    private String collaborators;
    private LocalDate planStart;
    private LocalDate planEnd;
    private Long projectId;
    private String projectName;
    private Long eqpId;
    private String eqpName;
    private Long itemId;
    private String itemName;
    private String resultSummary;
    private String remark;
    /** 建任务时可一并带入的交付物清单（名称/类型/必备） */
    private List<DeliverableItem> deliverables;

    @Data
    public static class DeliverableItem {
        private String name;
        private String deliverableType;
        private Integer requiredFlag;
        private String remark;
    }
}

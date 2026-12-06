package com.company.pm.task.dto.request;

import lombok.Data;

/**
 * 交付物新增/编辑入参。
 */
@Data
public class DeliverableSaveRequest {

    private String name;
    private String deliverableType;
    private Integer requiredFlag;
    private String remark;
}

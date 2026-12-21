package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;

/** 变更请求（人员离职/借调/资质失效/请假变更/需求变更等）。 */
@Data
public class ChangeSaveRequest {
    private String changeType;
    private String targetType = "PERSON";
    private Long targetId;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private String description;
    private String remark;
}

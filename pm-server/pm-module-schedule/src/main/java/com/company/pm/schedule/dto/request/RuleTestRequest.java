package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;

/** 规则测试器入参：选人员 + 日期范围，预览每天可用班次与命中的规则。 */
@Data
public class RuleTestRequest {
    private Long personId;
    private Long positionId;
    private LocalDate dateFrom;
    private LocalDate dateTo;
}

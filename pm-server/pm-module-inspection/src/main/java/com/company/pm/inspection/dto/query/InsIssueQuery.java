package com.company.pm.inspection.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 异常单列表查询：状态 / 等级 / 来源 / 设备 / 日期 / 关键字 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InsIssueQuery extends InsBaseQuery {

    /** OPEN / ACK / PROCESSING / RESOLVED / CLOSED / CANCELLED */
    private String status;
    /** LOW / MEDIUM / HIGH / URGENT */
    private String level;
    /** RECORD / TIMEOUT / CONSECUTIVE / MANUAL */
    private String source;
    private Long targetId;
    private Long taskId;
    private Long assigneeId;

    /** 按建单日筛选（含首尾两天） */
    private LocalDate dateFrom;
    private LocalDate dateTo;
}

package com.company.pm.inspection.dto.query;

import lombok.Data;

import java.time.LocalDate;

/**
 * 点检报表查询：日期区间（按任务业务日 {@code biz_date}，含首尾）。
 * 都不传时默认最近 7 天（含今天）；日期反了直接 13014。
 */
@Data
public class InsReportQuery {

    private LocalDate dateFrom;
    private LocalDate dateTo;
}

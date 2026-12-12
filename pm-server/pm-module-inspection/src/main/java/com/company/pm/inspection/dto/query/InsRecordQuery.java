package com.company.pm.inspection.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 记录列表查询。
 *
 * <p>{@code includeHistory} 默认 0：只返回<b>未被修订</b>的最新版本（{@code superseded = 0}）。
 * 报表和日常列表都必须用这个视图，否则一次修订会让同一单被算两遍。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InsRecordQuery extends InsBaseQuery {

    private Long taskId;
    private Long targetId;
    private Long executorId;
    /** NORMAL / ABNORMAL */
    private String result;

    /** 按提交日筛选（含首尾两天） */
    private LocalDate dateFrom;
    private LocalDate dateTo;

    /** 1 = 连被修订的旧版本一起返回（追溯用），默认 0 */
    private Integer includeHistory;

    public boolean history() {
        return includeHistory != null && includeHistory == 1;
    }
}

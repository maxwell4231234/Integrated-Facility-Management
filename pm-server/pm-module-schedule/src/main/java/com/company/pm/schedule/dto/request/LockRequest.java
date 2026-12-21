package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/** 批量锁定 / 解锁。传 ids 时按 id；否则按 planId + 日期/岗位/人员筛选。 */
@Data
public class LockRequest {
    private List<Long> ids;
    private Long planId;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private Long positionId;
    private Long personId;
    private Boolean locked = true;
}

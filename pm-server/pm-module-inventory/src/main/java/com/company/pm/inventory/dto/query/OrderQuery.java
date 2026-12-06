package com.company.pm.inventory.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 出入库单查询 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OrderQuery extends BaseQuery {
    /** IN / OUT */
    private String type;
    private String bizType;
    private String status;
    private Long warehouseId;
    private LocalDate startDate;
    private LocalDate endDate;
}

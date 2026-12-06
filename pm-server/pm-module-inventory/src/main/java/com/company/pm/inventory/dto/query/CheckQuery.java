package com.company.pm.inventory.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 盘点单查询 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CheckQuery extends BaseQuery {
    private Long warehouseId;
    private String status;
}

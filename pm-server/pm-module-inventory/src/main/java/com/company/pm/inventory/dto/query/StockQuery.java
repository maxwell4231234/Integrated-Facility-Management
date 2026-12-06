package com.company.pm.inventory.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 库存台账查询 */
@Data
@EqualsAndHashCode(callSuper = true)
public class StockQuery extends BaseQuery {
    private Long warehouseId;
    private Long locationId;
    private Long materialId;
    private String kind;
    /** true 只看低库存 */
    private Boolean lowStock;
}

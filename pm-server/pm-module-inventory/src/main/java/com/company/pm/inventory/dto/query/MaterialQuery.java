package com.company.pm.inventory.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 物料档案查询 */
@Data
@EqualsAndHashCode(callSuper = true)
public class MaterialQuery extends BaseQuery {
    private String kind;
    private Long categoryId;
    /** true 只看低库存 / null 全部 */
    private Boolean lowStock;
}

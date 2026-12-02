package com.company.pm.equipment.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 设备台账查询条件。locationId 传了就按该位置（含下级）过滤。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AssetQuery extends PageQuery {

    private Long categoryId;
    private Long locationId;
    private String system;
    private String status;
    private String critical;
    private String keyword;
    /** 1 只在账 / 0 只看已报废 / null 全部 */
    private Integer active;
    /** true 时按分类子树过滤（默认 true） */
    private Boolean includeChild = true;
}

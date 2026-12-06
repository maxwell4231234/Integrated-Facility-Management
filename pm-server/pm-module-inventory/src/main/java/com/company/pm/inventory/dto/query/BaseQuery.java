package com.company.pm.inventory.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 基础资料通用查询：关键字 + 启用状态 */
@Data
@EqualsAndHashCode(callSuper = true)
public class BaseQuery extends PageQuery {
    private String keyword;
    private Integer active;
}

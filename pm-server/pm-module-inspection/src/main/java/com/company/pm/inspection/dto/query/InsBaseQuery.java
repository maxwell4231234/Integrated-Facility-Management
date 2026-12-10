package com.company.pm.inspection.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 点检通用查询：关键字 + 启用状态 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InsBaseQuery extends PageQuery {
    private String keyword;
    private Integer active;
}

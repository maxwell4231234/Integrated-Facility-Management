package com.company.pm.inspection.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 项目库查询：关键字 + 类型 + 启用状态 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InsItemQuery extends InsBaseQuery {
    private String itemType;
}

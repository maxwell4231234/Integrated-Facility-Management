package com.company.pm.inspection.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 模板查询：关键字 + 状态 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InsTplQuery extends InsBaseQuery {
    private String status;
}

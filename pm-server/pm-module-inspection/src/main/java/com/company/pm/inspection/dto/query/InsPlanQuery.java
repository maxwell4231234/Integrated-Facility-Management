package com.company.pm.inspection.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 计划列表查询 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InsPlanQuery extends InsBaseQuery {

    /** ASSET / CATEGORY */
    private String targetType;
    /** DAY / WEEK / HALF_MONTH / MONTH / QUARTER / CUSTOM_DAYS */
    private String cycleType;
    private Long tplId;
    /** 按目标过滤：设备 id 或分类 id */
    private Long targetId;
}

package com.company.pm.maintenance.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ItemQuery extends PageQuery {

    private String keyword;
    private String system;
    private String mode;
    private String cycle;
    /** 1 启用 / 0 停用，null 全部 */
    private Integer active;
    /** 用于统计该年度排程情况，缺省当年 */
    private Integer year;
}

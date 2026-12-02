package com.company.pm.training.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class PlanQuery extends PageQuery {

    private Integer year;
    /** 计划月份 1-12 */
    private Integer month;
    /** DRAFT / PUBLISHED / CLOSED */
    private String status;
    /** CENTER / ONSITE / ONLINE */
    private String form;
    private String keyword;
    /** true 只看已实施 / false 只看未实施 / null 全部 */
    private Boolean implemented;
}

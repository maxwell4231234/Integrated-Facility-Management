package com.company.pm.maintenance.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ReportQuery extends PageQuery {

    /** 匹配设备编号 / 名称 / 位置 / 序号 */
    private String keyword;
    private String sysCode;
    private Integer year;
    private Integer month;
    /** DRAFT / DONE，null 全部 */
    private String status;
    /** 只看某条作业下的报告 */
    private Long workId;
}

package com.company.pm.project.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class ProjectQuery extends PageQuery {

    /** 编号 / 名称 / 施工单位 / 负责人 模糊匹配 */
    private String keyword;
    /** RENOVATE / REPAIR / NEWBUILD / SUPPORT */
    private String type;
    /** PLANNING / BIDDING / PREPARING / DOING / DONE / ACCEPTED */
    private String status;
    /** true 只看逾期（计划完工日已过且未完工） */
    private Boolean overdue;
    /** true 只看资料不齐（必备资料有缺项） */
    private Boolean docGap;
    /** 进度区间 */
    private Integer progressFrom;
    private Integer progressTo;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate planEndFrom;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate planEndTo;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startFrom;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startTo;
}

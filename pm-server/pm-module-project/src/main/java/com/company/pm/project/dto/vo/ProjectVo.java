package com.company.pm.project.dto.vo;

import com.company.pm.common.mask.MaskType;
import com.company.pm.common.mask.Masked;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class ProjectVo {

    private Long id;
    private String projectNo;
    private String name;
    private String type;
    private String typeLabel;
    private String contractor;
    private String owner;
    @Masked(module = "project", type = MaskType.PHONE)
    private String ownerPhone;
    @Masked(module = "project", type = MaskType.AMOUNT)
    private BigDecimal amount;

    private LocalDate startDate;
    private LocalDate planEndDate;
    private LocalDate actualEndDate;
    /** 「2026-03-01 ~ 2026-09-30」 */
    private String rangeLabel;

    private Integer progress;
    private String status;
    private String statusLabel;

    /** 逾期：计划完工日已过且未完工（实时算，不落库） */
    private Boolean overdue;
    private Integer overdueDays;
    /** 已完工但实际完工日晚于计划完工日的天数（延期完工，>0 才有意义） */
    private Integer delayDays;

    /** 最近上报日与距今天数 */
    private LocalDate lastReportDate;
    private Integer daysSinceReport;
    /** 进度长期未更新（默认 15 天） */
    private Boolean stale;

    /** 施工资料 */
    private Integer docCount;
    private Boolean docComplete;
    private Integer missingCount;
    /** 缺失的必备资料类别中文名，如「隐蔽验收记录」 */
    private List<String> missingDocs = new ArrayList<>();

    /** 进度上报次数 */
    private Integer reportCount;

    private String remark;
    private LocalDateTime createdAt;
}

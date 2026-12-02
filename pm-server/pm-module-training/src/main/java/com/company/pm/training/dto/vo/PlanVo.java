package com.company.pm.training.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class PlanVo {

    private Long id;
    /** TRN-2026-001 */
    private String planNo;
    private Integer year;
    private String topic;
    private String content;
    private String trainer;
    private String target;
    private Integer planMonth;
    /** 「3 月」 */
    private String planMonthLabel;

    /** 培训月份列表，如 [3, 9] */
    private java.util.List<Integer> months;
    /** 3、9 月 */
    private String monthsLabel;
    /** MONTH / QUARTER / HALF / YEAR */
    private String cycle;
    /** 月度 / 季度 / 半年 / 年度 */
    private String cycleLabel;
    private BigDecimal hours;
    private String form;
    private String formLabel;
    private String status;
    private String statusLabel;
    private LocalDateTime publishedAt;
    private String remark;
    private LocalDateTime createdAt;

    /** 实施次数（0 表示未实施） */
    private Integer recordCount;
    /** 是否已实施 */
    private Boolean implemented;
    /** 最近一次实施日期 */
    private LocalDate lastDate;
    /** 累计参训人次 */
    private Integer attendeeTotal;
    /** 已上传材料数（课件 + 签到表 + 照片） */
    private Integer attachCount;
}

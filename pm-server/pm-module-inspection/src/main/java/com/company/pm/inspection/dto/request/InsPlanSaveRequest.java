package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 计划保存。这里只做「必填 + 长度」这层，周期值格式、目标是否存在、
 * 模板有没有已发布版本、同目标同模板同周期同窗口是否重复（13012），全部在
 * {@code InsPlanService.save()} 里校验 —— 那些错误要带业务码，注解拦不住。
 */
@Data
public class InsPlanSaveRequest {

    @NotBlank(message = "计划名称不能为空")
    @Size(max = 100, message = "计划名称不能超过 100 字")
    private String name;

    /** ASSET 单台 / CATEGORY 分类（含子分类） */
    @NotBlank(message = "目标类型不能为空")
    private String targetType;

    @NotNull(message = "目标不能为空")
    private Long targetId;

    @NotNull(message = "模板不能为空")
    private Long tplId;

    @NotBlank(message = "周期类型不能为空")
    private String cycleType;

    /** WEEK 1,3,5 / MONTH 15 / QUARTER 1,4,7,10@10 / CUSTOM_DAYS 3；DAY 与 HALF_MONTH 可为空 */
    @Size(max = 64, message = "周期值不能超过 64 字")
    private String cycleValue;

    /** 逗号分隔的班次时间，下标即 slot */
    @NotBlank(message = "执行时间不能为空")
    @Size(max = 64, message = "执行时间不能超过 64 字")
    private String runTimes;

    @NotBlank(message = "窗口开始时间不能为空")
    @Size(max = 8, message = "窗口开始时间格式应为 HH:mm")
    private String windowStart;

    @NotBlank(message = "窗口结束时间不能为空")
    @Size(max = 8, message = "窗口结束时间格式应为 HH:mm")
    private String windowEnd;

    private Integer crossDay;

    private Integer advanceDays;

    private Integer delayDays;

    /** KEEPER / USER / GROUP */
    @NotBlank(message = "执行人类型不能为空")
    private String assigneeType;

    /** USER=用户 id / GROUP=分组 id / KEEPER 必须为空 */
    private Long assigneeId;

    /** KEEPER 模式下责任人缺失时的兜底分组 */
    private Long fallbackGroupId;

    private Integer skipWeekend;

    /** P1 节假日，本期只存不用 */
    private Integer skipHoliday;

    @NotNull(message = "生效日期不能为空")
    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    private Integer active;

    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;
}

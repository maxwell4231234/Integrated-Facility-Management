package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 点检计划（ins_plan）。一条计划 = 一个目标（单台设备或整个分类）× 一个模板 × 一套周期。
 * 周期语义见 InsCycleCalculator：HALF_MONTH 固定 1/16，MONTH 只允许 1-28，
 * QUARTER 用「1,4,7,10@10」表达「每季首月 10 号」。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_plan")
public class InsPlan extends BaseEntity {

    private String name;
    /** ASSET 单台 / CATEGORY 分类（含子分类） */
    private String targetType;
    /** 设备 id 或分类 id */
    private Long targetId;
    private Long tplId;
    /** DAY / WEEK / HALF_MONTH / MONTH / QUARTER / CUSTOM_DAYS */
    private String cycleType;
    /** 周几 1,3,5 / 几号 15 / 每 N 天 3 / 季度 1,4,7,10@10 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String cycleValue;
    /** 逗号分隔，下标即 slot */
    private String runTimes;
    /** HH:mm */
    private String windowStart;
    /** HH:mm；end <= start 视为跨天 */
    private String windowEnd;
    /** 窗口跨天时任务归班次开始日 */
    private Integer crossDay;
    /** 提前生成天数 */
    private Integer advanceDays;
    /** 允许延后天数，超时判定与补录共用 */
    private Integer delayDays;
    /** KEEPER / USER / GROUP */
    private String assigneeType;
    /** USER=用户 / GROUP=分组 / KEEPER 为空 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long assigneeId;
    /** KEEPER 模式下责任人缺失时的兜底分组 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long fallbackGroupId;
    private Integer skipWeekend;
    /** P1 节假日跳过；本期逻辑恒 false，字段先留 */
    private Integer skipHoliday;
    private LocalDate effectiveFrom;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate effectiveTo;
    /** 停用后不再生成；未执行任务作废（voidOnPlanDisable） */
    private Integer active;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}

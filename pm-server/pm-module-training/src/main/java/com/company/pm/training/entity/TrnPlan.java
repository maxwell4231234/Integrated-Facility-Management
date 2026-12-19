package com.company.pm.training.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 年度培训计划（trn_plan）—— 一个主题一条。
 * 是否已实施不看本表的 status，而看有没有 trn_record（status 只表达「草稿/已发布/已关闭」的流程态）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("trn_plan")
public class TrnPlan extends BaseEntity {

    /** 培训编号，形如 TRN-2026-001，年度内唯一 */
    private String planNo;
    /** 计划年度 */
    private Integer year;
    /** 培训主题 */
    private String topic;
    /** 培训内容 */
    private String content;
    /** 讲师（内部人员或外聘单位） */
    private String trainer;
    /** 培训对象（如「全体工程人员」「电梯班组」） */
    private String target;
    /** 计划起始月 1-12（周期从这里开始算） */
    private Integer planMonth;

    /** 培训月份，逗号分隔如 "3,9"。排期以它为准，老数据为空时回退到 cycle+planMonth */
    private String months;
    /**
     * 培训周期：MONTH 月度 / QUARTER 季度 / HALF 半年 / YEAR 年度。
     * 与 planMonth 一起决定矩阵里哪几个月有培训：季度 4 月 → 4/7/10，半年 4 月 → 4/10，年度 5 月 → 5。
     */
    private String cycle;
    /** 计划课时，允许 0.5 小时 */
    private BigDecimal hours;
    /** 培训形式：CENTER 集中授课 / ONSITE 现场实操 / ONLINE 线上学习 */
    private String form;
    /** DRAFT 草稿 / PUBLISHED 已发布 / CLOSED 已关闭 */
    private String status;
    /** 发布时间（撤回草稿时需显式写回 NULL，故字段策略用 ALWAYS） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime publishedAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long publishedBy;
    private String remark;
}

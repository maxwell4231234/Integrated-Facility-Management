package com.company.pm.training.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 培训计划某个月的状态（trn_plan_status）—— 矩阵格子里那三种颜色。
 *
 * <p>为什么单独建表：一个「月度」计划一年有 12 个格子，状态天然是「每条计划 × 每个月」。
 * 放在 trn_plan 上用 JSON 列也能存，但改一格就要整行重写，容易并发覆盖。
 *
 * <p>表里只存「人工设置过」的格子；没有记录的格子由程序按实施记录与当前月份推导
 * （有实施记录=完成，过了月份没实施=逾期，还没到=待开始），这样历史数据不用补录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("trn_plan_status")
public class TrnPlanStatus extends BaseEntity {

    /** 所属培训计划 */
    private Long planId;

    /** 月份 1-12 */
    private Integer month;

    /** DONE 完成 / PENDING 待开始 / OVERDUE 逾期 */
    private String status;

    /** 备注（可留空，用于记录「改状态」的原因） */
    private String remark;
}

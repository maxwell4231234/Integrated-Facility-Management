package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 一次维保作业（mnt_work）。年度维保计划的一格、月度维保计划的一行都是它。
 *
 * 唯一键 (year, item_id, month, seq)：同一项目同月第 N 次。
 * 重排排程时同槽位就地更新，作业 id 不变，登记状态与附件不会丢。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mnt_work")
public class MntWork extends BaseEntity {

    private Integer year;
    private Long itemId;
    /** 1-12 */
    private Integer month;
    /** 同月第几次，从 1 开始 */
    private Integer seq;
    /** 同月多次时的上/中/下，单次为空串 */
    private String half;
    /** 该次作业的周期代码，可被单格手工改写 */
    private String cycleCode;
    private LocalDate planDate;
    /** PENDING / DONE / DELAY / CANCEL */
    private String status;
    private LocalDate doneDate;
    /** 维保人 */
    private String inspector;
    /** 工单号 */
    private String workOrder;
    private String note;
}

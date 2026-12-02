package com.company.pm.equipment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 设备异动履历（eqp_log）：状态变更、调拨、维修、报废都记一条，
 * before/after 只存发生变化的字段，详情页按时间轴回放。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eqp_log")
public class EqpLog extends BaseEntity {

    private Long assetId;
    /** CREATE / UPDATE / STATUS / MOVE / REPAIR / SCRAP */
    private String type;
    private String beforeJson;
    private String afterJson;
    /** 变更原因，状态变更与调拨必填 */
    private String reason;
    /** 操作人姓名快照 */
    private String operator;
}

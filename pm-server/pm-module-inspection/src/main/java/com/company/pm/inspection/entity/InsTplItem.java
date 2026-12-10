package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 模板版本内项目（ins_tpl_item）。是 ins_item 在发布那一刻的快照，
 * 字段冗余存一份，项目改名/改阈值都不会回头改历史模板。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_tpl_item")
public class InsTplItem extends BaseEntity {

    /** ins_tpl_ver.id */
    private Long verId;
    /** 来源项目 id，仅追溯 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long srcItemId;
    /** 项目名称快照 */
    private String itemName;
    /** CHECK / NUMBER / TEXT / PHOTO / SINGLE / MULTI */
    private String itemType;
    /** NORMAL / RANGE / OPTION / NONE */
    private String judgeType;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String unit;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer numPrecision;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal minVal;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal maxVal;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String optionsJson;
    private Integer required;
    private Integer photoRequired;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String refImage;
    /** 分组标题，如「电气部分」 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String groupName;
    private Integer sortNo;
}

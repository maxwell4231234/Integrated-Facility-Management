package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 点检项目库（ins_item）。跨模板复用的标准条目，模板版本里存的是它的快照。
 * 改项目名称/阈值不影响已发布模板 —— 快照在 ins_tpl_item 里。
 * num_precision 对应方案稿的 precision：PRECISION 是 MariaDB 保留字，列名不能让。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_item")
public class InsItem extends BaseEntity {

    /** 项目编码 IP-0001，全局唯一 */
    private String code;
    /** 项目名称，如「配电柜指示灯」 */
    private String name;
    /** CHECK / NUMBER / TEXT / PHOTO / SINGLE / MULTI */
    private String itemType;
    /** NORMAL / RANGE / OPTION / NONE */
    private String judgeType;
    /** 单位，如 ℃ / MPa / A */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String unit;
    /** 小数位数，NUMBER 用 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer numPrecision;
    /** 下限（含） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal minVal;
    /** 上限（含） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal maxVal;
    /** 选项 JSON：[{"v":"正常","ok":true}] */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String optionsJson;
    /** 1 必填 */
    private Integer required;
    /** 1 必须拍照 */
    private Integer photoRequired;
    /** 参考图示相对路径 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String refImage;
    private Integer sortNo;
    /** 1 可用；停用后不再可选，已发布模板快照不受影响 */
    private Integer active;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}

package com.company.pm.equipment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 设备分类树（eqp_category）。分类带「参数模板」与「建议周期」，
 * 建账时自动带出，减少手工填。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eqp_category")
public class EqpCategory extends BaseEntity {

    /** 分类编码，唯一，如 HVAC-CHILLER */
    private String code;
    private String name;
    private Long parentId;
    /** 默认所属系统，取 MntConstants.SYSTEMS 的 key */
    private String system;
    /** 建议维保周期：HALF / MONTH / QUARTER / HALF_YEAR / YEAR */
    private String defaultCycle;
    /** 建议执行方式：SELF / OUT */
    private String defaultMode;
    /** 参数模板 JSON：[{"code":"cooling","name":"制冷量","unit":"kW"}] */
    private String paramTemplate;
    /** 展示编号前缀，留空则按 system 缩写生成（如 CHILLER → CHILL） */
    private String abbr;
    private Integer sort;
    private Integer active;
    private String remark;
}

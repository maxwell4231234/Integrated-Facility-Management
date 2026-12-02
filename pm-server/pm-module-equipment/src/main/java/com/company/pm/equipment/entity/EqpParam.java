package com.company.pm.equipment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 设备技术参数（eqp_param）：按分类模板生成的 KV 行，不同分类参数不同，不必给每类加列。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eqp_param")
public class EqpParam extends BaseEntity {

    private Long assetId;
    /** 参数编码，如 cooling */
    private String code;
    /** 参数名，如 制冷量 */
    private String name;
    /** 参数值。注意列名是 param_value：VALUE 在 H2 2.x 里是保留字 */
    private String paramValue;
    private String unit;
    private Integer sort;
}

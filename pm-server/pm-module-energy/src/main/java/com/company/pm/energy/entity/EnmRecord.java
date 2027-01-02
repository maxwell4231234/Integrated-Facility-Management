package com.company.pm.energy.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 能源管理-月度能耗记录。
 * 每（年、月、能源类型）一条公司级汇总；amount = ROUND(consumption × unit_price, 2) 由后端算好落库。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("enm_record")
public class EnmRecord extends BaseEntity {

    private Integer year;
    private Integer month;
    /** WATER / ELECTRIC / GAS / FUEL */
    private String energyType;
    private BigDecimal consumption;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private String remark;
}

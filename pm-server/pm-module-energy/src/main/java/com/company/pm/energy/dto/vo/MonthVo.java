package com.company.pm.energy.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 某个月的能耗汇总（4 类能源各一项，按水/电/燃气/燃油顺序） */
@Data
public class MonthVo {

    private Integer month;
    /** 当月是否有任意一类能源已录入 */
    private Boolean saved;
    /** 当月费用合计（元），仅合计金额（不跨类型合计用量） */
    private BigDecimal totalAmount;
    private List<MonthItemVo> items;
}

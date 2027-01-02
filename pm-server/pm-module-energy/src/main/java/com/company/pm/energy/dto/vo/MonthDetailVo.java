package com.company.pm.energy.dto.vo;

import lombok.Data;

import java.util.List;

/** 某月录入弹窗回显：4 类能源，未录入的带出上月单价方便默认填充 */
@Data
public class MonthDetailVo {

    private Integer year;
    private Integer month;
    private List<MonthItemVo> items;
}

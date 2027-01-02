package com.company.pm.energy.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 某年度 12 个月能耗（月度能耗页列表数据） */
@Data
public class RecordYearVo {

    private Integer year;
    private List<MonthVo> months;
    /** 全年费用合计（元） */
    private BigDecimal totalAmount;
}

package com.company.pm.energy.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 月度能耗导入行：列顺序 = 年份 / 月份 / 能源类型 / 用量 / 单价 / 备注。
 * 能源类型可填编码 WATER/ELECTRIC/GAS/FUEL 或中文名 水/电/燃气/燃油。
 */
@Data
public class RecordImportRow {

    @ExcelProperty("年份")
    private String year;

    @ExcelProperty("月份")
    private String month;

    @ExcelProperty("能源类型")
    private String energyType;

    @ExcelProperty("用量")
    private String consumption;

    @ExcelProperty("单价")
    private String unitPrice;

    @ExcelProperty("备注")
    private String remark;
}

package com.company.pm.energy.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/** 年度汇总导出行：4 类能源 + 合计行 */
@Data
public class SummaryExportRow {

    @ExcelProperty("能源类型")
    @ColumnWidth(12)
    private String energyType;

    @ExcelProperty("年累计用量")
    @ColumnWidth(14)
    private java.math.BigDecimal consumption;

    @ExcelProperty("单位")
    @ColumnWidth(8)
    private String unit;

    @ExcelProperty("年平均单价(元)")
    @ColumnWidth(15)
    private Double avgUnitPrice;

    @ExcelProperty("年累计费用(元)")
    @ColumnWidth(16)
    private java.math.BigDecimal amount;

    @ExcelProperty("年度预算(元)")
    @ColumnWidth(16)
    private java.math.BigDecimal annualBudget;

    @ExcelProperty("年度预算执行率YTD(%)")
    @ColumnWidth(20)
    private Double ytdRate;

    @ExcelProperty("全年预算完成度(%)")
    @ColumnWidth(18)
    private Double annualCompletionRate;

    @ExcelProperty("费用同比(%)")
    @ColumnWidth(12)
    private Double amountYoy;

    @ExcelProperty("用量同比(%)")
    @ColumnWidth(12)
    private Double consumptionYoy;
}

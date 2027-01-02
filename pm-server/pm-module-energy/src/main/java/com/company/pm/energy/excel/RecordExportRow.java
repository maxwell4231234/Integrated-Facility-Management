package com.company.pm.energy.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/** 月度明细导出行：行 = 月 × 能源类型（12 × 4 = 48 行） */
@Data
public class RecordExportRow {

    @ExcelProperty("年份")
    @ColumnWidth(8)
    private Integer year;

    @ExcelProperty("月份")
    @ColumnWidth(6)
    private Integer month;

    @ExcelProperty("能源类型")
    @ColumnWidth(10)
    private String energyType;

    @ExcelProperty("用量")
    @ColumnWidth(14)
    private java.math.BigDecimal consumption;

    @ExcelProperty("单位")
    @ColumnWidth(8)
    private String unit;

    @ExcelProperty("单价(元)")
    @ColumnWidth(12)
    private java.math.BigDecimal unitPrice;

    @ExcelProperty("费用(元)")
    @ColumnWidth(14)
    private java.math.BigDecimal amount;

    @ExcelProperty("预算(元)")
    @ColumnWidth(14)
    private java.math.BigDecimal budget;

    @ExcelProperty("达成率(%)")
    @ColumnWidth(11)
    private Double rate;

    @ExcelProperty("用量环比(%)")
    @ColumnWidth(13)
    private Double consumptionMom;

    @ExcelProperty("用量同比(%)")
    @ColumnWidth(13)
    private Double consumptionYoy;

    @ExcelProperty("费用环比(%)")
    @ColumnWidth(13)
    private Double amountMom;

    @ExcelProperty("费用同比(%)")
    @ColumnWidth(13)
    private Double amountYoy;

    @ExcelProperty("备注")
    @ColumnWidth(28)
    private String remark;
}

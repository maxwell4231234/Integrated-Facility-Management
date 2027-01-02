package com.company.pm.energy.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

import java.math.BigDecimal;

/** 预算矩阵导出行：4 类能源 + 合计行 */
@Data
public class BudgetExportRow {

    @ExcelProperty("能源类型")
    @ColumnWidth(12)
    private String energyType;

    @ExcelProperty("1月")
    @ColumnWidth(13)
    private BigDecimal m1;
    @ExcelProperty("2月")
    @ColumnWidth(13)
    private BigDecimal m2;
    @ExcelProperty("3月")
    @ColumnWidth(13)
    private BigDecimal m3;
    @ExcelProperty("4月")
    @ColumnWidth(13)
    private BigDecimal m4;
    @ExcelProperty("5月")
    @ColumnWidth(13)
    private BigDecimal m5;
    @ExcelProperty("6月")
    @ColumnWidth(13)
    private BigDecimal m6;
    @ExcelProperty("7月")
    @ColumnWidth(13)
    private BigDecimal m7;
    @ExcelProperty("8月")
    @ColumnWidth(13)
    private BigDecimal m8;
    @ExcelProperty("9月")
    @ColumnWidth(13)
    private BigDecimal m9;
    @ExcelProperty("10月")
    @ColumnWidth(13)
    private BigDecimal m10;
    @ExcelProperty("11月")
    @ColumnWidth(13)
    private BigDecimal m11;
    @ExcelProperty("12月")
    @ColumnWidth(13)
    private BigDecimal m12;

    @ExcelProperty("年合计")
    @ColumnWidth(15)
    private BigDecimal total;
}

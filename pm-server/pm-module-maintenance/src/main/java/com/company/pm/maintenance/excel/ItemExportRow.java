package com.company.pm.maintenance.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 年度维保计划导出/模板。列顺序与现场在用的表格一致：
 * 名称、系统、方式、周期、内容、责任方、1—12 月、计划次数、完成率、备注。
 * 导出的文件可以直接再次导入（尺码识别按表头中文关键字）。
 */
@Data
public class ItemExportRow {

    @ExcelProperty(value = "序号", index = 0)
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty(value = "维保名称", index = 1)
    @ColumnWidth(34)
    private String name;

    @ExcelProperty(value = "所属系统", index = 2)
    @ColumnWidth(14)
    private String system;

    @ExcelProperty(value = "执行方式", index = 3)
    @ColumnWidth(12)
    private String mode;

    @ExcelProperty(value = "维保周期", index = 4)
    @ColumnWidth(10)
    private String cycle;

    @ExcelProperty(value = "维保内容描述", index = 5)
    @ColumnWidth(46)
    private String content;

    @ExcelProperty(value = "执行责任方", index = 6)
    @ColumnWidth(14)
    private String owner;

    @ExcelProperty(value = "1月", index = 7)
    private String month1;
    @ExcelProperty(value = "2月", index = 8)
    private String month2;
    @ExcelProperty(value = "3月", index = 9)
    private String month3;
    @ExcelProperty(value = "4月", index = 10)
    private String month4;
    @ExcelProperty(value = "5月", index = 11)
    private String month5;
    @ExcelProperty(value = "6月", index = 12)
    private String month6;
    @ExcelProperty(value = "7月", index = 13)
    private String month7;
    @ExcelProperty(value = "8月", index = 14)
    private String month8;
    @ExcelProperty(value = "9月", index = 15)
    private String month9;
    @ExcelProperty(value = "10月", index = 16)
    private String month10;
    @ExcelProperty(value = "11月", index = 17)
    private String month11;
    @ExcelProperty(value = "12月", index = 18)
    private String month12;

    @ExcelProperty(value = "全年计划次数", index = 19)
    @ColumnWidth(12)
    private Integer planCount;

    @ExcelProperty(value = "已完成次数", index = 20)
    @ColumnWidth(12)
    private Integer doneCount;

    @ExcelProperty(value = "完成率", index = 21)
    @ColumnWidth(10)
    private String rate;

    @ExcelProperty(value = "年度状态", index = 22)
    @ColumnWidth(10)
    private String yearStatus;

    @ExcelProperty(value = "备注", index = 23)
    @ColumnWidth(20)
    private String remark;

    @ExcelProperty(value = "起始月", index = 24)
    @ColumnWidth(8)
    private Integer startMonth;

    @ExcelProperty(value = "基准日", index = 25)
    @ColumnWidth(8)
    private Integer anchorDay;

    @ExcelProperty(value = "维保单位", index = 26)
    @ColumnWidth(16)
    private String vendor;

    @ExcelProperty(value = "合同编号", index = 27)
    @ColumnWidth(16)
    private String contractNo;

    @ExcelProperty(value = "合同到期", index = 28)
    @ColumnWidth(12)
    private String contractEnd;

    public void setMonth(int month, String text) {
        switch (month) {
            case 1 -> month1 = text;
            case 2 -> month2 = text;
            case 3 -> month3 = text;
            case 4 -> month4 = text;
            case 5 -> month5 = text;
            case 6 -> month6 = text;
            case 7 -> month7 = text;
            case 8 -> month8 = text;
            case 9 -> month9 = text;
            case 10 -> month10 = text;
            case 11 -> month11 = text;
            case 12 -> month12 = text;
            default -> {
            }
        }
    }
}

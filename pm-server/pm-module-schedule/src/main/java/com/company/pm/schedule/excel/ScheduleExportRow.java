package com.company.pm.schedule.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 月度排班表导出。列固定 31 天，小月空着——比动态表头好维护，
 * 现场打印时也一致（每月同一张表）。
 */
@Data
public class ScheduleExportRow {

    @ExcelProperty(value = "序号", index = 0)
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty(value = "岗位", index = 1)
    @ColumnWidth(14)
    private String postName;

    @ExcelProperty(value = "姓名", index = 2)
    @ColumnWidth(10)
    private String staffName;

    @ExcelProperty(value = "1", index = 3)
    @ColumnWidth(5)
    private String d1;
    @ExcelProperty(value = "2", index = 4)
    @ColumnWidth(5)
    private String d2;
    @ExcelProperty(value = "3", index = 5)
    @ColumnWidth(5)
    private String d3;
    @ExcelProperty(value = "4", index = 6)
    @ColumnWidth(5)
    private String d4;
    @ExcelProperty(value = "5", index = 7)
    @ColumnWidth(5)
    private String d5;
    @ExcelProperty(value = "6", index = 8)
    @ColumnWidth(5)
    private String d6;
    @ExcelProperty(value = "7", index = 9)
    @ColumnWidth(5)
    private String d7;
    @ExcelProperty(value = "8", index = 10)
    @ColumnWidth(5)
    private String d8;
    @ExcelProperty(value = "9", index = 11)
    @ColumnWidth(5)
    private String d9;
    @ExcelProperty(value = "10", index = 12)
    @ColumnWidth(5)
    private String d10;
    @ExcelProperty(value = "11", index = 13)
    @ColumnWidth(5)
    private String d11;
    @ExcelProperty(value = "12", index = 14)
    @ColumnWidth(5)
    private String d12;
    @ExcelProperty(value = "13", index = 15)
    @ColumnWidth(5)
    private String d13;
    @ExcelProperty(value = "14", index = 16)
    @ColumnWidth(5)
    private String d14;
    @ExcelProperty(value = "15", index = 17)
    @ColumnWidth(5)
    private String d15;
    @ExcelProperty(value = "16", index = 18)
    @ColumnWidth(5)
    private String d16;
    @ExcelProperty(value = "17", index = 19)
    @ColumnWidth(5)
    private String d17;
    @ExcelProperty(value = "18", index = 20)
    @ColumnWidth(5)
    private String d18;
    @ExcelProperty(value = "19", index = 21)
    @ColumnWidth(5)
    private String d19;
    @ExcelProperty(value = "20", index = 22)
    @ColumnWidth(5)
    private String d20;
    @ExcelProperty(value = "21", index = 23)
    @ColumnWidth(5)
    private String d21;
    @ExcelProperty(value = "22", index = 24)
    @ColumnWidth(5)
    private String d22;
    @ExcelProperty(value = "23", index = 25)
    @ColumnWidth(5)
    private String d23;
    @ExcelProperty(value = "24", index = 26)
    @ColumnWidth(5)
    private String d24;
    @ExcelProperty(value = "25", index = 27)
    @ColumnWidth(5)
    private String d25;
    @ExcelProperty(value = "26", index = 28)
    @ColumnWidth(5)
    private String d26;
    @ExcelProperty(value = "27", index = 29)
    @ColumnWidth(5)
    private String d27;
    @ExcelProperty(value = "28", index = 30)
    @ColumnWidth(5)
    private String d28;
    @ExcelProperty(value = "29", index = 31)
    @ColumnWidth(5)
    private String d29;
    @ExcelProperty(value = "30", index = 32)
    @ColumnWidth(5)
    private String d30;
    @ExcelProperty(value = "31", index = 33)
    @ColumnWidth(5)
    private String d31;

    @ExcelProperty(value = "出勤天数", index = 34)
    @ColumnWidth(10)
    private Integer workDays;
}

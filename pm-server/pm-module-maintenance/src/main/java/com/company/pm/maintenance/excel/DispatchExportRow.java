package com.company.pm.maintenance.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 月度维保计划导出。
 *
 * 只输出「下达给执行方」需要的计划信息：序号、计划周、项目、系统、方式、内容、责任方、备注。
 * 完成情况 / 签字 / 完成日期 / 维保人 / 工单号 属于执行回填，不进计划表。
 */
@Data
public class DispatchExportRow {

    @ExcelProperty(value = "序号", index = 0)
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty(value = "计划时间", index = 1)
    @ColumnWidth(16)
    private String planWeek;

    @ExcelProperty(value = "维保项目", index = 2)
    @ColumnWidth(34)
    private String name;

    @ExcelProperty(value = "所属系统", index = 3)
    @ColumnWidth(14)
    private String system;

    @ExcelProperty(value = "执行方式", index = 4)
    @ColumnWidth(12)
    private String mode;

    @ExcelProperty(value = "维保内容", index = 5)
    @ColumnWidth(46)
    private String content;

    @ExcelProperty(value = "执行责任方", index = 6)
    @ColumnWidth(14)
    private String owner;

    @ExcelProperty(value = "备注", index = 7)
    @ColumnWidth(24)
    private String note;
}

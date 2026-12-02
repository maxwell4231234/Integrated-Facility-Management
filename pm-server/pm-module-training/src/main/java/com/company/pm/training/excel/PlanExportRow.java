package com.company.pm.training.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 年度培训计划导出 / 导入模板。列顺序与现场在用的表一致。
 * 导出的文件可以直接当模板改，导入按表头中文匹配列。
 */
@Data
public class PlanExportRow {

    @ExcelProperty(value = "序号", index = 0)
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty(value = "培训编号", index = 1)
    @ColumnWidth(14)
    private String planNo;

    @ExcelProperty(value = "月份", index = 2)
    @ColumnWidth(14)
    private String month;

    @ExcelProperty(value = "培训主题", index = 3)
    @ColumnWidth(34)
    private String topic;

    @ExcelProperty(value = "培训形式", index = 4)
    @ColumnWidth(12)
    private String form;

    @ExcelProperty(value = "培训对象", index = 5)
    @ColumnWidth(22)
    private String target;

    @ExcelProperty(value = "讲师", index = 6)
    @ColumnWidth(14)
    private String trainer;

    @ExcelProperty(value = "培训内容", index = 7)
    @ColumnWidth(46)
    private String content;

    @ExcelProperty(value = "实施状态", index = 8)
    @ColumnWidth(10)
    private String implStatus;

    @ExcelProperty(value = "实施次数", index = 9)
    @ColumnWidth(9)
    private Integer recordCount;

    @ExcelProperty(value = "参训人次", index = 10)
    @ColumnWidth(9)
    private Integer attendeeTotal;

    @ExcelProperty(value = "最近实施", index = 11)
    @ColumnWidth(12)
    private String lastDate;

    @ExcelProperty(value = "计划状态", index = 12)
    @ColumnWidth(10)
    private String status;

    @ExcelProperty(value = "备注", index = 13)
    @ColumnWidth(24)
    private String remark;
}

package com.company.pm.task.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 任务管理台账导出列。列顺序即台账导出列（含序号/进度/状态）。
 * 导入模板见 {@link TaskImportRow}（9 列，不含进度/状态；进度与状态由流程推进）。
 * 日期用字符串，兼容「2026-12-06」「2026/12/6」等写法。
 */
@Data
public class TaskExportRow {

    @ExcelProperty(value = "序号", index = 0)
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty(value = "任务编号", index = 1)
    @ColumnWidth(14)
    private String taskNo;

    @ExcelProperty(value = "任务名称", index = 2)
    @ColumnWidth(28)
    private String name;

    @ExcelProperty(value = "任务类型", index = 3)
    @ColumnWidth(12)
    private String taskType;

    @ExcelProperty(value = "优先级", index = 4)
    @ColumnWidth(8)
    private String priority;

    @ExcelProperty(value = "责任人", index = 5)
    @ColumnWidth(14)
    private String ownerName;

    @ExcelProperty(value = "计划开始", index = 6)
    @ColumnWidth(12)
    private String planStart;

    @ExcelProperty(value = "计划结束", index = 7)
    @ColumnWidth(12)
    private String planEnd;

    @ExcelProperty(value = "进度", index = 8)
    @ColumnWidth(8)
    private Integer progress;

    @ExcelProperty(value = "状态", index = 9)
    @ColumnWidth(10)
    private String status;

    @ExcelProperty(value = "任务描述", index = 10)
    @ColumnWidth(40)
    private String description;

    @ExcelProperty(value = "备注", index = 11)
    @ColumnWidth(20)
    private String remark;
}

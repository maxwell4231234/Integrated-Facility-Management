package com.company.pm.task.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 任务管理导入模板 / 导入解析行。
 *
 * 导入只接收可编辑字段（任务编号可指定并按编号匹配，留空自动生成）；
 * 进度 / 状态由系统流程（开始、上报、完成、取消）推进，不通过导入修改。
 */
@Data
public class TaskImportRow {

    @ExcelProperty(value = "任务编号", index = 0)
    @ColumnWidth(18)
    private String taskNo;

    @ExcelProperty(value = "任务名称", index = 1)
    @ColumnWidth(28)
    private String name;

    @ExcelProperty(value = "任务类型", index = 2)
    @ColumnWidth(12)
    private String taskType;

    @ExcelProperty(value = "优先级", index = 3)
    @ColumnWidth(8)
    private String priority;

    @ExcelProperty(value = "责任人", index = 4)
    @ColumnWidth(14)
    private String ownerName;

    @ExcelProperty(value = "计划开始", index = 5)
    @ColumnWidth(14)
    private String planStart;

    @ExcelProperty(value = "计划结束", index = 6)
    @ColumnWidth(14)
    private String planEnd;

    @ExcelProperty(value = "任务描述", index = 7)
    @ColumnWidth(40)
    private String description;

    @ExcelProperty(value = "备注", index = 8)
    @ColumnWidth(20)
    private String remark;
}

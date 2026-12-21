package com.company.pm.schedule.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 岗位覆盖需求导入行。岗位/班次模板填名称。
 * 周期类型可填 每日/工作日/周末/节假日/自定义，或 DAILY/WORKDAY/WEEKEND/HOLIDAY/CUSTOM；
 * 自定义周期在「星期」列填 1-7（1=周一…7=周日，逗号分隔）。
 */
@Data
public class DemandImportRow {

    @ExcelProperty("需求名称")
    private String name;

    @ExcelProperty("岗位")
    private String positionName;

    @ExcelProperty("班次模板")
    private String shiftName;

    @ExcelProperty("最少人数")
    private String minCount;

    @ExcelProperty("最多人数")
    private String maxCount;

    @ExcelProperty("优先级")
    private String priority;

    @ExcelProperty("允许超配")
    private String allowOverstaff;

    @ExcelProperty("周期类型")
    private String templateType;

    @ExcelProperty("星期")
    private String weekdays;

    @ExcelProperty("开始日期")
    private String dateFrom;

    @ExcelProperty("结束日期")
    private String dateTo;

    @ExcelProperty("启用")
    private String active;

    @ExcelProperty("备注")
    private String remark;
}

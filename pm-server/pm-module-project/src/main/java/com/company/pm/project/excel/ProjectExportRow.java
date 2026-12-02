package com.company.pm.project.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/** 工程台账导出（16 列） */
@Data
public class ProjectExportRow {

    @ExcelProperty("序号")
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty("工程编号")
    @ColumnWidth(18)
    private String projectNo;

    @ExcelProperty("工程名称")
    @ColumnWidth(30)
    private String name;

    @ExcelProperty("类型")
    @ColumnWidth(12)
    private String type;

    @ExcelProperty("施工单位")
    @ColumnWidth(24)
    private String contractor;

    @ExcelProperty("负责人")
    @ColumnWidth(10)
    private String owner;

    @ExcelProperty("联系电话")
    @ColumnWidth(14)
    private String ownerPhone;

    @ExcelProperty("金额（元）")
    @ColumnWidth(14)
    private String amount;

    @ExcelProperty("开工日期")
    @ColumnWidth(12)
    private String startDate;

    @ExcelProperty("计划完工")
    @ColumnWidth(12)
    private String planEndDate;

    @ExcelProperty("实际完工")
    @ColumnWidth(12)
    private String actualEndDate;

    @ExcelProperty("进度")
    @ColumnWidth(10)
    private String progress;

    @ExcelProperty("状态")
    @ColumnWidth(10)
    private String status;

    @ExcelProperty("逾期天数")
    @ColumnWidth(10)
    private String overdueDays;

    @ExcelProperty("资料情况")
    @ColumnWidth(22)
    private String docStatus;

    @ExcelProperty("备注")
    @ColumnWidth(24)
    private String remark;
}

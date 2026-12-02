package com.company.pm.equipment.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 设备台账导出 / 导入模板。列顺序为现场习惯：先定位（编号、名称、分类、位置），再铭牌、责任、时间、状态。
 * 导出文件可直接改完再导入（按「设备编号」判重）。
 */
@Data
public class AssetExportRow {

    @ExcelProperty(value = "序号", index = 0)
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty(value = "设备编号", index = 1)
    @ColumnWidth(18)
    private String eqpNo;

    @ExcelProperty(value = "设备名称", index = 2)
    @ColumnWidth(28)
    private String name;

    @ExcelProperty(value = "设备分类", index = 3)
    @ColumnWidth(18)
    private String categoryName;

    @ExcelProperty(value = "所属系统", index = 4)
    @ColumnWidth(14)
    private String systemLabel;

    @ExcelProperty(value = "位置", index = 5)
    @ColumnWidth(26)
    private String locationPath;

    @ExcelProperty(value = "位置补充", index = 6)
    @ColumnWidth(18)
    private String installPlace;

    @ExcelProperty(value = "品牌", index = 7)
    @ColumnWidth(12)
    private String brand;

    @ExcelProperty(value = "规格型号", index = 8)
    @ColumnWidth(20)
    private String model;

    @ExcelProperty(value = "出厂编号", index = 9)
    @ColumnWidth(18)
    private String serialNo;

    @ExcelProperty(value = "功率/容量", index = 10)
    @ColumnWidth(12)
    private String power;

    @ExcelProperty(value = "责任人", index = 11)
    @ColumnWidth(14)
    private String keeper;

    @ExcelProperty(value = "供应商", index = 12)
    @ColumnWidth(20)
    private String vendor;

    @ExcelProperty(value = "安装日期", index = 13)
    @ColumnWidth(12)
    private String installDate;

    @ExcelProperty(value = "质保到期", index = 14)
    @ColumnWidth(12)
    private String warrantyEnd;

    @ExcelProperty(value = "状态", index = 15)
    @ColumnWidth(10)
    private String statusLabel;

    @ExcelProperty(value = "关键等级", index = 16)
    @ColumnWidth(10)
    private String critical;

    @ExcelProperty(value = "维保项目数", index = 17)
    @ColumnWidth(10)
    private Integer mntCount;

    @ExcelProperty(value = "最近实施", index = 18)
    @ColumnWidth(12)
    private String lastMntDate;

    @ExcelProperty(value = "下次计划", index = 19)
    @ColumnWidth(12)
    private String nextMntDate;

    @ExcelProperty(value = "备注", index = 20)
    @ColumnWidth(26)
    private String remark;
}

package com.company.pm.equipment.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 导入行。只认这几列，其余列忽略。
 * 「设备分类」「位置」填名称或编码都可以；「所属系统」留空时取分类的系统。
 */
@Data
public class AssetImportRow {

    @ExcelProperty("设备编号")
    private String eqpNo;

    @ExcelProperty("设备名称")
    private String name;

    @ExcelProperty("设备分类")
    private String categoryName;

    @ExcelProperty("所属系统")
    private String systemLabel;

    @ExcelProperty("位置")
    private String locationPath;

    @ExcelProperty("位置补充")
    private String installPlace;

    @ExcelProperty("品牌")
    private String brand;

    @ExcelProperty("规格型号")
    private String model;

    @ExcelProperty("出厂编号")
    private String serialNo;

    @ExcelProperty("功率/容量")
    private String power;

    @ExcelProperty("责任人")
    private String keeper;

    @ExcelProperty("供应商")
    private String vendor;

    @ExcelProperty("安装日期")
    private String installDate;

    @ExcelProperty("质保到期")
    private String warrantyEnd;

    @ExcelProperty("状态")
    private String statusLabel;

    @ExcelProperty("关键等级")
    private String critical;

    @ExcelProperty("备注")
    private String remark;
}

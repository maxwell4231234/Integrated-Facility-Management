package com.company.pm.inventory.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 物料导入行。只认这几列，其余列忽略。
 * 「分类」填名称即可；「类别」填「备件/物料/工具/耗材」或编码 PART/MATERIAL/TOOL/CONSUMABLE；「默认库房」填名称。
 */
@Data
public class MaterialImportRow {

    @ExcelProperty("物料编号")
    private String code;

    @ExcelProperty("物料名称")
    private String name;

    @ExcelProperty("分类")
    private String categoryName;

    @ExcelProperty("类别")
    private String kindLabel;

    @ExcelProperty("规格型号")
    private String spec;

    @ExcelProperty("单位")
    private String unit;

    @ExcelProperty("参考单价")
    private String refPrice;

    @ExcelProperty("安全库存")
    private String minStock;

    @ExcelProperty("上限库存")
    private String maxStock;

    @ExcelProperty("保质期(天)")
    private String shelfLifeDays;

    @ExcelProperty("默认库房")
    private String defaultWarehouseName;

    @ExcelProperty("条码")
    private String barcode;

    @ExcelProperty("备注")
    private String remark;
}

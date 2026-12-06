package com.company.pm.inventory.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/**
 * 物料档案导出 / 导入模板。列顺序：编号、名称、分类、类别、规格、单位、参考单价、安全库存、上限库存、保质期、默认库房、条码、备注。
 * 导出文件可直接改完再导入（按「物料编号」判重）。
 */
@Data
public class MaterialExportRow {

    @ExcelProperty(value = "序号", index = 0)
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty(value = "物料编号", index = 1)
    @ColumnWidth(16)
    private String code;

    @ExcelProperty(value = "物料名称", index = 2)
    @ColumnWidth(26)
    private String name;

    @ExcelProperty(value = "分类", index = 3)
    @ColumnWidth(16)
    private String categoryName;

    @ExcelProperty(value = "类别", index = 4)
    @ColumnWidth(12)
    private String kindLabel;

    @ExcelProperty(value = "规格型号", index = 5)
    @ColumnWidth(20)
    private String spec;

    @ExcelProperty(value = "单位", index = 6)
    @ColumnWidth(8)
    private String unit;

    @ExcelProperty(value = "参考单价", index = 7)
    @ColumnWidth(12)
    private String refPrice;

    @ExcelProperty(value = "安全库存", index = 8)
    @ColumnWidth(12)
    private String minStock;

    @ExcelProperty(value = "上限库存", index = 9)
    @ColumnWidth(12)
    private String maxStock;

    @ExcelProperty(value = "保质期(天)", index = 10)
    @ColumnWidth(12)
    private Integer shelfLifeDays;

    @ExcelProperty(value = "默认库房", index = 11)
    @ColumnWidth(16)
    private String defaultWarehouseName;

    @ExcelProperty(value = "条码", index = 12)
    @ColumnWidth(18)
    private String barcode;

    @ExcelProperty(value = "当前库存", index = 13)
    @ColumnWidth(12)
    private String totalQty;

    @ExcelProperty(value = "备注", index = 14)
    @ColumnWidth(26)
    private String remark;
}

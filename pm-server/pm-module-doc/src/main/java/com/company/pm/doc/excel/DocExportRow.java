package com.company.pm.doc.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

@Data
public class DocExportRow {

    @ExcelProperty("序号")
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty("文件编号")
    @ColumnWidth(16)
    private String fileNo;

    @ExcelProperty("文件名称")
    @ColumnWidth(34)
    private String name;

    @ExcelProperty("类别")
    @ColumnWidth(14)
    private String category;

    @ExcelProperty("所在文件夹")
    @ColumnWidth(22)
    private String folderPath;

    @ExcelProperty("适用岗位")
    @ColumnWidth(22)
    private String applyPost;

    @ExcelProperty("当前版本")
    @ColumnWidth(10)
    private String versionLabel;

    @ExcelProperty("状态")
    @ColumnWidth(10)
    private String status;

    @ExcelProperty("发布日期")
    @ColumnWidth(12)
    private String publishDate;

    @ExcelProperty("生效日期")
    @ColumnWidth(12)
    private String effectiveDate;

    @ExcelProperty("编制人")
    @ColumnWidth(10)
    private String author;

    @ExcelProperty("审核人")
    @ColumnWidth(10)
    private String reviewer;

    @ExcelProperty("当前文件")
    @ColumnWidth(30)
    private String currentName;

    @ExcelProperty("备注")
    @ColumnWidth(30)
    private String remark;
}

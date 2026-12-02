package com.company.pm.contract.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

@Data
public class ContractExportRow {

    @ExcelProperty("序号")
    @ColumnWidth(6)
    private Integer no;

    @ExcelProperty("合同编号")
    @ColumnWidth(20)
    private String contractNo;

    @ExcelProperty("合同名称")
    @ColumnWidth(34)
    private String name;

    @ExcelProperty("乙方")
    @ColumnWidth(26)
    private String partyB;

    @ExcelProperty("类型")
    @ColumnWidth(10)
    private String type;

    @ExcelProperty("签订日期")
    @ColumnWidth(13)
    private String signDate;

    @ExcelProperty("生效日期")
    @ColumnWidth(13)
    private String effectiveStart;

    @ExcelProperty("到期日期")
    @ColumnWidth(13)
    private String effectiveEnd;

    @ExcelProperty("金额（元）")
    @ColumnWidth(14)
    private String amount;

    @ExcelProperty("付款方式")
    @ColumnWidth(14)
    private String payMethod;

    @ExcelProperty("联系人")
    @ColumnWidth(12)
    private String contact;

    @ExcelProperty("联系电话")
    @ColumnWidth(15)
    private String phone;

    @ExcelProperty("状态")
    @ColumnWidth(10)
    private String status;

    @ExcelProperty("剩余天数")
    @ColumnWidth(12)
    private String daysLeft;

    @ExcelProperty("关联项目")
    @ColumnWidth(40)
    private String items;

    @ExcelProperty("备注")
    @ColumnWidth(30)
    private String remark;
}

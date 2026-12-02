package com.company.pm.training.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 导入读取用的行。只声明可填写的列，按表头中文匹配，
 * 所以模板里多出来的「序号」「培训编号」「实施状态」等列有值也不影响。
 *
 * 数字类字段一律用 String 接收：现场表格里常写成「3月」「1.5小时」「两小时」，
 * 用数字类型会直接抛转换异常，拿字符串再手工解析更宽容。
 */
@Data
public class PlanImportRow {

    @ExcelProperty("月份")
    private String month;

    @ExcelProperty("培训主题")
    private String topic;

    @ExcelProperty("培训形式")
    private String form;

    @ExcelProperty("培训对象")
    private String target;

    @ExcelProperty("讲师")
    private String trainer;

    @ExcelProperty("培训内容")
    private String content;

    @ExcelProperty("备注")
    private String remark;
}

package com.company.pm.schedule.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 排班人员导入行。按「工号」判重；未填工号的一律按新增处理。
 * 班组/主岗位/兼任岗位/资质名称/偏好班次填系统中已有的名称；兼任岗位多个用逗号或顿号分隔。
 */
@Data
public class PersonImportRow {

    @ExcelProperty("姓名")
    private String name;

    @ExcelProperty("工号")
    private String staffNo;

    @ExcelProperty("手机号")
    private String phone;

    @ExcelProperty("班组")
    private String teamName;

    @ExcelProperty("主岗位")
    private String primaryPositionName;

    @ExcelProperty("在职状态")
    private String employmentStatus;

    @ExcelProperty("允许夜班")
    private String allowNight;

    @ExcelProperty("节假日可排")
    private String holidayWork;

    @ExcelProperty("兼任岗位")
    private String extraPositionNames;

    @ExcelProperty("资质名称")
    private String qualificationName;

    @ExcelProperty("证书编号")
    private String certNo;

    @ExcelProperty("资质有效期至")
    private String qualValidTo;

    @ExcelProperty("偏好班次")
    private String preferredShiftName;

    @ExcelProperty("最大周工时")
    private String maxWeeklyHours;

    @ExcelProperty("最大连续工作天数")
    private String maxContinuousDays;

    @ExcelProperty("最小休息时长")
    private String minRestHours;

    @ExcelProperty("备注")
    private String remark;
}

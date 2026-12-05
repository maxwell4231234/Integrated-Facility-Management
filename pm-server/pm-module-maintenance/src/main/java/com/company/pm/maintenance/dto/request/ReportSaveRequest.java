package com.company.pm.maintenance.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 保存维保报告。字段与 A4 表单一一对应，照片不在其中（只存浏览器本地）。
 */
@Data
public class ReportSaveRequest {

    @NotBlank(message = "设备系统不能为空")
    private String sysCode;

    @NotBlank(message = "保养类别不能为空")
    private String tplCode;

    @Size(max = 64)
    private String titlePrefix;

    @Min(value = 2000, message = "年度不合法")
    @Max(value = 2100, message = "年度不合法")
    private Integer reportYear;

    @Min(value = 1, message = "月份不合法")
    @Max(value = 12, message = "月份不合法")
    private Integer reportMonth;

    /** DRAFT / DONE */
    private String status;

    @Size(max = 32)
    private String seq;

    @Size(max = 64)
    private String devNo;
    @Size(max = 128)
    private String devName;
    @Size(max = 128)
    private String devModel;
    @Size(max = 128)
    private String devLoc;
    @Size(max = 64)
    private String careTime;
    @Size(max = 64)
    private String owner;
    @Size(max = 128)
    private String vendor;
    @Size(max = 64)
    private String worker;

    @Size(max = 2000)
    private String materials;
    @Size(max = 2000)
    private String testRun;
    @Size(max = 1000)
    private String remark;
    @Size(max = 4000)
    private String extraItems;

    /** 检查项快照，一项一行；新建时不传则按模板填 */
    @Size(max = 4000)
    private String itemsText;

    @Size(max = 64)
    private String archiveDept;
    private LocalDate archiveDate;
    @Size(max = 64)
    private String archiver;
    @Size(max = 64)
    private String reviewer;
    private Integer oppo;
    @Size(max = 64)
    private String oppoReviewer;
    private LocalDate reviewDate;

    @Size(max = 4000)
    private String photoPages;

    private Long workId;
    private Long itemId;
    private Long eqpId;
}

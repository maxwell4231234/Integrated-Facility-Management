package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 维保报告设备模板（mnt_report_tpl）：一类设备系统一条。
 * 首次启动由 ReportTplSeeder 从 report-templates.json 灌入，之后可在页面在线编辑。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mnt_report_tpl")
public class MntReportTpl extends BaseEntity {

    /** 模板代码，如 elevator；创建后不建议改（报告按它回查模板） */
    private String sysCode;
    private String sysName;
    /** 标题前缀默认值，如「电梯」 */
    private String shortName;
    /** 对应维保模块的系统分类（HVAC/PLUMBING/...），用于从作业自动匹配模板 */
    private String mntSystem;
    private String docNo;
    private String docVersion;
    private String effDate;
    private Integer sortNo;
    private Integer active;
}

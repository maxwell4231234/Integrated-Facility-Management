package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 维保报告保养类别（mnt_report_tpl_cat）。
 * items 与 materials 均为换行分隔的纯文本：一项一行，编辑和打印都最省事。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mnt_report_tpl_cat")
public class MntReportTplCat extends BaseEntity {

    private Long tplId;
    private String catCode;
    private String catName;
    /** 检查（保养）内容，一项一行（纯文本视图，供旧版本读取与检索） */
    private String items;
    /** 结构化检查项模板 JSON：[{id,name}]，与 items 双写，本字段是真源 */
    private String itemsJson;
    /** 维修（保养）材料，可多行 */
    private String materials;
    private Integer sortNo;
}

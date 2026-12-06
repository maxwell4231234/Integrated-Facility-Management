package com.company.pm.maintenance.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 一条检查项（结构化）。
 *
 * <p>与旧 {@code items_text} 的关系：items_text 是「只存名称、一行一项」的纯文本视图，
 * 供旧版本读取、LIKE 检索、导出使用；本结构是填报与渲染的真源。
 *
 * <p>{@code id} 在报告内唯一且<b>生成后不再变</b> —— 照片通过它关联到具体检查项，
 * 若用数组下标，用户插入/删除一项就会让照片挂错。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReportItem(
        String id,
        String name,
        /** tpl = 模板项（不可删）/ extra = 用户补充项（可删） */
        String source,
        /** OK / NG / NA / null（未填，打印为空白格） */
        String result,
        /** 实测值或问题描述 */
        String note,
        /** 处理措施；阶段 2 不做界面，保留字段供后续闭环使用 */
        String action
) {

    public static final String SOURCE_TPL = "tpl";
    public static final String SOURCE_EXTRA = "extra";

    public static ReportItem tpl(String id, String name) {
        return new ReportItem(id, name, SOURCE_TPL, null, "", "");
    }

    public static ReportItem extra(String id, String name) {
        return new ReportItem(id, name, SOURCE_EXTRA, null, "", "");
    }
}

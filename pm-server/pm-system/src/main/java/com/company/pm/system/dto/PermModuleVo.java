package com.company.pm.system.dto;

import lombok.Data;

import java.util.List;

/**
 * 权限矩阵的一行：一个**子模块**（{@code maintenance.reports}）可授予哪些动作。
 *
 * <p>以前一行是「模块」，于是 11 个模块里的 53 个子模块在界面上全挤成一行——想给某人
 * 「只能填报告不能改模板」表达不出来。现在行粒度是子模块，{@code module} /
 * {@code moduleLabel} 只用于左列分组（同一模块的行共用一个分组标题）。
 *
 * <p>数据全部由 {@code PermissionCatalog} 生成，前端不硬编码任何模块/动作：
 * 新增模块时只改目录一处；注解写了、目录登记了，页面自动多一行。
 */
@Data
public class PermModuleVo {

    /** 权限码全码：模块码 或 模块.子模块（如 {@code maintenance.reports}） */
    private String code;
    /** 行名：子模块中文名（如「维保报告」） */
    private String label;
    /** 所属模块码，用于左列分组 */
    private String module;
    /** 所属模块中文名，用于左列分组标题 */
    private String moduleLabel;
    /** 该行可授予的动作清单 */
    private List<Action> actions;

    public PermModuleVo() {
    }

    public PermModuleVo(String code, String label, String module, String moduleLabel,
                        List<Action> actions) {
        this.code = code;
        this.label = label;
        this.module = module;
        this.moduleLabel = moduleLabel;
        this.actions = actions;
    }

    @Data
    public static class Action {

        private String code;
        private String label;
        /** 表头短名：列宽不够时用 */
        private String shortLabel;
        /** 悬停提示：这个动作到底管什么 */
        private String hint;

        public Action() {
        }

        public Action(String code, String label, String shortLabel, String hint) {
            this.code = code;
            this.label = label;
            this.shortLabel = shortLabel;
            this.hint = hint;
        }
    }
}

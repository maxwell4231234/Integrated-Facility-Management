package com.company.pm.system.dto;

import lombok.Data;

import java.util.List;

/**
 * 权限矩阵的列定义：一个模块下可授予哪些动作。
 * 由后端返回，前端不硬编码——新增模块或动作时只改这里，页面自动跟上。
 */
@Data
public class PermModuleVo {

    private String code;
    private String label;
    /** 该模块下的动作清单 */
    private List<Action> actions;

    public PermModuleVo() {
    }

    public PermModuleVo(String code, String label, List<Action> actions) {
        this.code = code;
        this.label = label;
        this.actions = actions;
    }

    @Data
    public static class Action {

        private String code;
        private String label;
        /** 悬停提示：这个动作到底管什么 */
        private String hint;

        public Action() {
        }

        public Action(String code, String label, String hint) {
            this.code = code;
            this.label = label;
            this.hint = hint;
        }
    }
}

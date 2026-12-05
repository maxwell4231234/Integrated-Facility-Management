package com.company.pm.common.mask;

import com.company.pm.common.base.PermissionAction;

/**
 * 敏感字段类型。每种类型自带「掩码后长什么样」与「需要哪个权限才给看明文」。
 *
 * <p>金额特殊：它不是字符串，掩码成 {@code "***"} 会把 JSON 类型从 number 变成 string，
 * 前端表格排序、图表、合计全都会错。所以金额在无权限时序列化为 {@code null}，
 * 由前端按同一份权限判定渲染成 {@code ***}（前端只做显示，后端保证值根本没出库）。
 */
public enum MaskType {

    /** 金额：无权限时返回 null */
    AMOUNT(PermissionAction.AMOUNT) {
        @Override
        public Object mask(Object value) {
            return null;
        }
    },
    /** 电话：13812345678 → 138****5678 */
    PHONE(PermissionAction.CONTACT) {
        @Override
        public Object mask(Object value) {
            String s = text(value);
            if (s.length() < 7) {
                return s.isEmpty() ? s : "****";
            }
            return s.substring(0, 3) + "****" + s.substring(s.length() - 4);
        }
    },
    /** 联系人姓名：张三 → 张* */
    NAME(PermissionAction.CONTACT) {
        @Override
        public Object mask(Object value) {
            String s = text(value);
            if (s.isEmpty()) {
                return s;
            }
            return s.charAt(0) + "*".repeat(Math.max(1, s.length() - 1));
        }
    },
    /** 邮箱：zhangsan@a.com → z***@a.com */
    EMAIL(PermissionAction.CONTACT) {
        @Override
        public Object mask(Object value) {
            String s = text(value);
            int at = s.indexOf('@');
            if (at <= 0) {
                return s.isEmpty() ? s : "****";
            }
            return s.charAt(0) + "***" + s.substring(at);
        }
    };

    private final String permission;

    MaskType(String permission) {
        this.permission = permission;
    }

    /** 需要哪个动作才看得到明文（模块由 {@link Masked#module()} 给出） */
    public String getPermission() {
        return permission;
    }

    public abstract Object mask(Object value);

    protected static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}

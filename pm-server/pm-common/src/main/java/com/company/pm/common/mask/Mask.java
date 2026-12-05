package com.company.pm.common.mask;

import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;

import java.math.BigDecimal;

/**
 * 脱敏的工具入口，给「不走 Jackson」的出口用——主要是 Excel 导出和归档快照。
 *
 * <p>为什么要单独有一套：导出走 EasyExcel，直接读 {@code *ExportRow} 对象，
 * 序列化器根本不会介入。如果只在 VO 上打 {@code @Masked} 而不管导出，
 * 就会出现「列表里看不到金额，一导出全在里面」的洞——这种洞比完全不脱敏更危险。
 */
public final class Mask {

    private Mask() {
    }

    /** 当前登录用户能否看到该敏感字段的明文（无登录态视为可见） */
    public static boolean visible(String module, MaskType type) {
        LoginUser user = UserContext.get();
        if (user == null || type == null) {
            return true;
        }
        return user.hasPerm(module, type.getPermission());
    }

    /** 金额单元格：无权限给 {@code ***}，有权限按两位小数 */
    public static String amountCell(String module, BigDecimal value, String placeholder) {
        if (!visible(module, MaskType.AMOUNT)) {
            return placeholder;
        }
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    /** 文本单元格：空值给占位符，无权限给掩码 */
    public static String textCell(String module, MaskType type, String value, String placeholder) {
        if (value == null || value.isBlank()) {
            return placeholder;
        }
        if (visible(module, type)) {
            return value;
        }
        Object masked = type.mask(value);
        return masked == null ? placeholder : String.valueOf(masked);
    }
}

package com.company.pm.common.security;

import com.company.pm.common.base.PermissionAction;

/**
 * 权限码解析。
 *
 * <p>权限码有两级：{@code module} 与 {@code module.submodule}（如 {@code maintenance.reports}）。
 * 判定时按「具体 → 概括」逐级回退，这条规则是整个改造**不需要迁移线上权限数据**的关键：
 *
 * <pre>
 * 需要 maintenance.reports:write
 *   持有 maintenance.reports:write  ✓ 精确命中（细粒度授权）
 *   持有 maintenance.reports:*      ✓ 子模块全权
 *   持有 maintenance:write          ✓ 模块级同名动作（老数据就是这个形态）
 *   持有 maintenance:*              ✓ 模块全权
 *   持有 *:*                        ✓ 超级管理员
 * </pre>
 *
 * <p>因此 {@code sql/06-permission-3tier.sql} 与 {@code DataSeeder} 播下的
 * {@code ENGINEER / maintenance / write} 这类记录，在新子模块码下**行为完全不变**；
 * 想细控时再补一条 {@code maintenance.reports:write} 即可。
 */
public final class PermissionCode {

    private PermissionCode() {
    }

    /** 拼子模块全码，sub 为空则返回模块码 */
    public static String of(String module, String sub) {
        return (sub == null || sub.isBlank()) ? module : module + "." + sub;
    }

    /** 取模块部分：{@code maintenance.reports} → {@code maintenance} */
    public static String moduleOf(String code) {
        if (code == null) {
            return null;
        }
        int i = code.indexOf('.');
        return i < 0 ? code : code.substring(0, i);
    }

    /** 取子模块部分；模块级码返回 null */
    public static String subOf(String code) {
        if (code == null) {
            return null;
        }
        int i = code.indexOf('.');
        return i < 0 ? null : code.substring(i + 1);
    }

    /** 是否子模块码 */
    public static boolean isSub(String code) {
        return code != null && code.indexOf('.') >= 0;
    }

    /**
     * 该动作是否被「已持有」的授权满足。
     *
     * <p>注意 {@code manage}：它是历史并集（write ∪ delete），
     * 持有 manage 可以满足 write/delete；但**请求 manage 时必须显式持有 manage**，
     * 否则「给了 write 就等于给了 manage」会让权限层层放大。
     */
    public static boolean satisfiedBy(String held, String required) {
        return PermissionAction.impliedBy(held, required);
    }
}

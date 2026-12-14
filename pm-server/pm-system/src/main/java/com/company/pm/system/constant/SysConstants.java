package com.company.pm.system.constant;

/**
 * 系统管理模块的权限码。
 *
 * <p>system 模块以前把 {@code "system"} 直接写在注解里，是全项目唯一没有常量类的模块，
 * 于是它也是唯一没法按子模块拆的一个（用户/角色/部门/字典/归档/审计/任务日志/存储
 * 全挤在一个 {@code system} 码下，想给「只能看审计日志」的角色表达不出来）。
 * 这里补齐常量，与 {@code PermissionCatalog} 的登记一一对应。
 */
public final class SysConstants {

    public static final String MODULE = "system";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_ARCHIVES = MODULE + ".archives";
    public static final String SUB_AUDIT_LOGS = MODULE + ".auditLogs";
    public static final String SUB_DEPTS = MODULE + ".depts";
    public static final String SUB_DICT = MODULE + ".dict";
    public static final String SUB_JOB_LOGS = MODULE + ".jobLogs";
    public static final String SUB_ROLES = MODULE + ".roles";
    public static final String SUB_STORAGE = MODULE + ".storage";
    public static final String SUB_USERS = MODULE + ".users";

    private SysConstants() {
    }
}

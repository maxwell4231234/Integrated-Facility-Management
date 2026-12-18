package com.company.pm.common.audit;

/**
 * 业务层在「修改」前把实体旧快照放进这里，切面会写入审计 before_json。
 * 用法：update 前 fetch 旧对象 → AuditContext.setBefore(old)。
 */
public final class AuditContext {

    private static final ThreadLocal<String> BEFORE = new ThreadLocal<>();
    private static final ThreadLocal<String> AFTER = new ThreadLocal<>();
    private static final ThreadLocal<Long> TARGET_ID = new ThreadLocal<>();

    private AuditContext() {
    }

    public static void setBefore(String beforeJson) {
        BEFORE.set(beforeJson);
    }

    public static String takeBefore() {
        String v = BEFORE.get();
        BEFORE.remove();
        return v;
    }

    /** 业务层显式指定审计 after_json（不传则由切面按方法入参生成） */
    public static void setAfter(String afterJson) {
        AFTER.set(afterJson);
    }

    public static String takeAfter() {
        String v = AFTER.get();
        AFTER.remove();
        return v;
    }

    public static void setTargetId(Long id) {
        TARGET_ID.set(id);
    }

    public static Long takeTargetId() {
        Long v = TARGET_ID.get();
        TARGET_ID.remove();
        return v;
    }

    public static void clear() {
        BEFORE.remove();
        AFTER.remove();
        TARGET_ID.remove();
    }
}

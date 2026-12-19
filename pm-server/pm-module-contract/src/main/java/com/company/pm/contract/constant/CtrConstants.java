package com.company.pm.contract.constant;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 合同模块常量。
 *
 * 口径：一条 ctr_contract = 一份合同台账记录；
 * status 只表达「生效中 / 已到期 / 已终止」三种终态，其中「已到期」由 effective_end 与今天比较得出，
 * 展示时实时计算（避免用户不点刷新就看不到到期），refresh-status 负责批量落库。
 */
public final class CtrConstants {

    private CtrConstants() {
    }

    public static final String MODULE = "contract";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_CONTRACTS = MODULE + ".contracts";

    // ---------------------------------------------------------------- 合同类型

    public static final String TYPE_SERVICE = "SERVICE";
    public static final String TYPE_ENGINEERING = "ENGINEERING";
    public static final String TYPE_PURCHASE = "PURCHASE";

    public static final Map<String, String> TYPES = new LinkedHashMap<>();

    static {
        TYPES.put(TYPE_SERVICE, "服务类");
        TYPES.put(TYPE_ENGINEERING, "工程类");
        TYPES.put(TYPE_PURCHASE, "采购类");
    }

    // ---------------------------------------------------------------- 合同状态

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_EXPIRED = "EXPIRED";
    public static final String STATUS_TERMINATED = "TERMINATED";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_ACTIVE, "生效中");
        STATUS_LABELS.put(STATUS_EXPIRED, "已到期");
        STATUS_LABELS.put(STATUS_TERMINATED, "已终止");
    }

    // ---------------------------------------------------------------- 付款方式

    public static final Map<String, String> PAY_METHODS = new LinkedHashMap<>();

    static {
        PAY_METHODS.put("MONTH", "按月支付");
        PAY_METHODS.put("QUARTER", "按季支付");
        PAY_METHODS.put("HALF_YEAR", "按半年支付");
        PAY_METHODS.put("YEAR", "按年支付");
        PAY_METHODS.put("ONCE", "一次性支付");
        PAY_METHODS.put("PROGRESS", "按进度支付");
    }

    // ---------------------------------------------------------------- 到期档位

    /** 门户待办与快捷筛选的默认档位：90 / 30 / 7 天 */
    public static final int[] EXPIRY_BUCKETS = {90, 30, 7};

    /** 默认到期提醒天数 */
    public static final int DEFAULT_EXPIRY_DAYS = 90;

    /** 到期清单接口允许的最大天数（防止 today.plusDays(days) 溢出/扫全表） */
    public static final int EXPIRING_MAX_DAYS = 3650;

    /** 到期清单接口单次最多返回条数（超出请缩小 days 或用台账列表筛选） */
    public static final int EXPIRING_MAX_ROWS = 200;

    // ---------------------------------------------------------------- 工具方法

    public static String typeLabel(String code) {
        return TYPES.getOrDefault(code, code == null ? "" : code);
    }

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String payMethodLabel(String code) {
        return PAY_METHODS.getOrDefault(code, code == null ? "" : code);
    }

    public static boolean isType(String code) {
        return code != null && TYPES.containsKey(code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    /**
     * 展示状态：已终止保持终止；否则按到期日判断。
     * effective_end 为空视为长期有效。
     */
    public static String calcStatus(String status, LocalDate effectiveEnd, LocalDate today) {
        if (STATUS_TERMINATED.equals(status)) {
            return STATUS_TERMINATED;
        }
        LocalDate d = today == null ? LocalDate.now() : today;
        if (effectiveEnd != null && effectiveEnd.isBefore(d)) {
            return STATUS_EXPIRED;
        }
        return STATUS_ACTIVE;
    }

    /** 剩余天数：到期日 - 今天；已过期为负数，无到期日返回 null */
    public static Integer daysLeft(LocalDate effectiveEnd, LocalDate today) {
        if (effectiveEnd == null) {
            return null;
        }
        LocalDate d = today == null ? LocalDate.now() : today;
        return (int) ChronoUnit.DAYS.between(d, effectiveEnd);
    }

    /** 是否在 N 天内到期（含今天，不含已过期） */
    public static boolean expiring(LocalDate effectiveEnd, LocalDate today, int days) {
        Integer left = daysLeft(effectiveEnd, today);
        return left != null && left >= 0 && left <= days;
    }

    /**
     * 两个生效区间是否重叠。null 端点视为无限（无起始 / 长期有效）。
     * 用于「一个维保项目同一时间只允许一份有效合同」的校验。
     */
    public static boolean overlap(LocalDate s1, LocalDate e1, LocalDate s2, LocalDate e2) {
        if (e1 != null && s2 != null && e1.isBefore(s2)) {
            return false;
        }
        if (e2 != null && s1 != null && e2.isBefore(s1)) {
            return false;
        }
        return true;
    }

    /** 区间展示：2026-01-01 ~ 2026-12-31；缺失端用「长期」 */
    public static String rangeLabel(LocalDate start, LocalDate end) {
        String s = start == null ? "长期" : start.toString();
        String e = end == null ? "长期" : end.toString();
        return s + " ~ " + e;
    }
}

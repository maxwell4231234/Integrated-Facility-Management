package com.company.pm.energy.constant;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 能源管理模块常量。
 *
 * <p>口径：
 * <ul>
 *   <li>能源类型固定四类：水 WATER(m³) / 电 ELECTRIC(kWh) / 燃气 GAS(m³) / 燃油 FUEL(L)，
 *       库只存编码字符串；不同单位不跨类型合计用量，只合计费用（元）。</li>
 *   <li>月度记录按（年、月、能源类型）一条公司级汇总：录用量 + 单价，费用由后端
 *       {@code ROUND(用量 × 单价, 2)} 落库，不支持手工改金额。</li>
 *   <li>预算只做费用预算（元），按（年、月、能源类型）存；年预算 = 12 个月之和。</li>
 *   <li>用量 3 位小数、单价 4 位小数、金额/预算 2 位小数。</li>
 * </ul>
 */
public final class EnmConstants {

    private EnmConstants() {
    }

    /** 模块编码，必须与 ModuleCode.ENERGY.code 一致；注解属性要求编译期常量 */
    public static final String MODULE = "energy";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应 */
    public static final String SUB_RECORDS = MODULE + ".records";
    public static final String SUB_BUDGETS = MODULE + ".budgets";
    public static final String SUB_ANALYSIS = MODULE + ".analysis";

    // ---------------------------------------------------------------- 能源类型

    public static final String WATER = "WATER";
    public static final String ELECTRIC = "ELECTRIC";
    public static final String GAS = "GAS";
    public static final String FUEL = "FUEL";

    /** 固定展示顺序：水 → 电 → 燃气 → 燃油 */
    public static final List<String> TYPES = List.of(WATER, ELECTRIC, GAS, FUEL);

    public static final Map<String, String> TYPE_LABELS = new LinkedHashMap<>();
    public static final Map<String, String> TYPE_UNITS = new LinkedHashMap<>();

    static {
        TYPE_LABELS.put(WATER, "水");
        TYPE_LABELS.put(ELECTRIC, "电");
        TYPE_LABELS.put(GAS, "燃气");
        TYPE_LABELS.put(FUEL, "燃油");

        TYPE_UNITS.put(WATER, "m³");
        TYPE_UNITS.put(ELECTRIC, "kWh");
        TYPE_UNITS.put(GAS, "m³");
        TYPE_UNITS.put(FUEL, "L");
    }

    // ---------------------------------------------------------------- 边界

    public static final int MIN_YEAR = 2000;
    public static final int MAX_YEAR = 2100;

    public static final int SCALE_CONSUMPTION = 3;
    public static final int SCALE_PRICE = 4;
    public static final int SCALE_AMOUNT = 2;

    public static final BigDecimal MAX_CONSUMPTION = new BigDecimal("1000000000000");
    public static final BigDecimal MAX_PRICE = new BigDecimal("1000000");
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000000");
    public static final BigDecimal MAX_BUDGET = new BigDecimal("1000000000000");
    public static final int MAX_REMARK_LEN = 500;

    // ---------------------------------------------------------------- 预算填充方式

    public static final String MODE_COPY_LAST_YEAR = "copyLastYear";
    public static final String MODE_SPREAD_ANNUAL = "spreadAnnual";

    // ---------------------------------------------------------------- 工具

    public static boolean isType(String code) {
        return code != null && TYPE_LABELS.containsKey(code);
    }

    public static boolean validYear(Integer year) {
        return year != null && year >= MIN_YEAR && year <= MAX_YEAR;
    }

    public static boolean validMonth(Integer month) {
        return month != null && month >= 1 && month <= 12;
    }

    /** 编码或中文名 → 标准编码（导入容错：支持填写 水/电/燃气/燃油 或 WATER/ELECTRIC/...）；无法识别返回 null */
    public static String normalizeType(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim();
        if (v.isEmpty()) {
            return null;
        }
        String up = v.toUpperCase();
        if (TYPE_LABELS.containsKey(up)) {
            return up;
        }
        for (Map.Entry<String, String> e : TYPE_LABELS.entrySet()) {
            if (e.getValue().equals(v)) {
                return e.getKey();
            }
        }
        return null;
    }

    public static String labelOf(String code) {
        return TYPE_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String unitOf(String code) {
        return TYPE_UNITS.getOrDefault(code, "");
    }
}

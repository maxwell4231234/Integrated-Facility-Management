package com.company.pm.schedule.constant;

import com.company.pm.common.exception.BizException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 排班模块常量与默认约束。
 *
 * 口径：一条 sch_schedule = 某人某天上一个班次。请假/休息不落行，缺席即休息，
 * 因此「一天一人最多一班」由唯一键 (year, month, day, staff_id) 兜底。
 */
public final class SchConstants {

    private SchConstants() {
    }

    public static final String MODULE = "schedule";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_POSTS = MODULE + ".posts";
    public static final String SUB_SCHEDULES = MODULE + ".schedules";
    public static final String SUB_SHIFTS = MODULE + ".shifts";
    public static final String SUB_STAFFS = MODULE + ".staffs";
    public static final String SUB_VERSIONS = MODULE + ".versions";

    /** 排班明细状态 */
    public static final String STATUS_WORK = "WORK";
    public static final String STATUS_REST = "REST";
    public static final String STATUS_LEAVE = "LEAVE";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_WORK, "上班");
        STATUS_LABELS.put(STATUS_REST, "休息");
        STATUS_LABELS.put(STATUS_LEAVE, "请假");
    }

    /** 来源：自动生成 / 手工调整 */
    public static final String SOURCE_AUTO = "AUTO";
    public static final String SOURCE_MANUAL = "MANUAL";

    // ---------------------------------------------------------------- 岗位休息规则

    /** 上 X 休 Y 轮转（如 上二休一） */
    public static final String RULE_CYCLE = "CYCLE";
    /** 每月休 N 天（如 月休四天） */
    public static final String RULE_MONTH_REST = "MONTH_REST";
    /** 固定星期休（如上五休二 = 周六周日休） */
    public static final String RULE_WEEKEND = "WEEKEND";

    public static final Map<String, String> RULE_LABELS = new LinkedHashMap<>();

    static {
        RULE_LABELS.put(RULE_CYCLE, "上X休Y轮转");
        RULE_LABELS.put(RULE_MONTH_REST, "月休N天");
        RULE_LABELS.put(RULE_WEEKEND, "固定星期休");
    }

    /** 1=周一 … 7=周日，与数据库 weekday 口径一致 */
    public static final String[] WEEKDAY_CN = {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    public static String weekdayCn(int weekday) {
        return weekday >= 1 && weekday <= 7 ? WEEKDAY_CN[weekday] : "";
    }

    public static String ruleLabel(String type, Integer cycleWork, Integer cycleRest,
                                   Integer monthRest, String restWeekdays) {
        String t = type == null ? RULE_MONTH_REST : type;
        switch (t) {
            case RULE_CYCLE: {
                int w = cycleWork == null || cycleWork < 1 ? 5 : cycleWork;
                // 与 restQuotaDays / ruleWorkOn 统一：负数按默认 2，0 就是休 0 天（不再悄悄改成 2 天）
                int r = cycleRest == null || cycleRest < 0 ? 2 : cycleRest;
                return "上 " + w + " 休 " + r;
            }
            case RULE_WEEKEND: {
                String days = restWeekdays == null || restWeekdays.isBlank() ? "6,7" : restWeekdays;
                StringBuilder sb = new StringBuilder();
                for (int wd : parseWeekdays(days)) {
                    sb.append(weekdayCn(wd));
                }
                return sb.length() == 0 ? "固定星期休" : sb + "休";
            }
            case RULE_MONTH_REST:
            default: {
                int n = monthRest == null || monthRest < 0 ? 4 : monthRest;
                return "月休 " + n + " 天";
            }
        }
    }

    /** 解析 "6,7" → [6,7]，非法值忽略 */
    public static java.util.List<Integer> parseWeekdays(String text) {
        java.util.List<Integer> list = new java.util.ArrayList<>();
        if (text == null || text.isBlank()) {
            return list;
        }
        for (String part : text.split("[,，\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                int v = Integer.parseInt(part.trim());
                if (v >= 1 && v <= 7 && !list.contains(v)) {
                    list.add(v);
                }
            } catch (NumberFormatException ignored) {
                // 忽略脏值
            }
        }
        java.util.Collections.sort(list);
        return list;
    }

    /**
     * 该岗位每人每月应休息的天数（由规则换算），用于「月休四天/上二休一」这类口径的校验与统计。
     */
    public static int restQuotaDays(String ruleType, Integer cycleWork, Integer cycleRest,
                                    Integer monthRest, String restWeekdays, int year, int month) {
        int dayCount = daysInMonth(year, month);
        String t = ruleType == null ? RULE_MONTH_REST : ruleType;
        switch (t) {
            case RULE_CYCLE: {
                int w = cycleWork == null || cycleWork < 1 ? 5 : cycleWork;
                int r = cycleRest == null || cycleRest < 0 ? 2 : cycleRest;
                int len = w + r;
                return len <= 0 ? 0 : Math.round(dayCount * (float) r / len);
            }
            case RULE_WEEKEND: {
                java.util.List<Integer> days = parseWeekdays(
                        restWeekdays == null || restWeekdays.isBlank() ? "6,7" : restWeekdays);
                int count = 0;
                for (int d = 1; d <= dayCount; d++) {
                    // 用 ISO 口径：周一=1 … 周日=7
                    if (days.contains(java.time.LocalDate.of(year, month, d).getDayOfWeek().getValue())) {
                        count++;
                    }
                }
                return count;
            }
            case RULE_MONTH_REST:
            default: {
                int n = monthRest == null || monthRest < 0 ? 4 : monthRest;
                return Math.min(n, dayCount);
            }
        }
    }

    /**
     * 该人按规则是否「应该上班」。只是排班时的**优先顺序**，不是硬过滤：
     * 规则说休但当天缺人，仍可能被排上（否则「编制 5 人 + 月休 4 天 + 工作日要 5 人」永远有缺口）。
     *
     * @param personIndex 同岗位内的人员序号（0 起），用于错开轮转
     * @param personCount 同岗位人数
     */
    public static boolean ruleWorkOn(String ruleType, Integer cycleWork, Integer cycleRest,
                                     Integer monthRest, String restWeekdays,
                                     int year, int month, int day,
                                     int personIndex, int personCount) {
        String t = ruleType == null ? RULE_MONTH_REST : ruleType;
        if (RULE_WEEKEND.equals(t)) {
            java.util.List<Integer> days = parseWeekdays(
                    restWeekdays == null || restWeekdays.isBlank() ? "6,7" : restWeekdays);
            int wd = java.time.LocalDate.of(year, month, day).getDayOfWeek().getValue();
            return !days.contains(wd);
        }
        if (RULE_CYCLE.equals(t)) {
            int w = cycleWork == null || cycleWork < 1 ? 5 : cycleWork;
            int r = cycleRest == null || cycleRest < 0 ? 2 : cycleRest;
            int len = w + r;
            if (len <= 0) {
                return true;
            }
            int offset = personCount <= 0 ? 0 : (personIndex * len) / personCount;
            return ((day - 1 + offset) % len) < w;
        }
        // 月休 N 天：按 每 ceil(天数/N) 天休 1 天，同岗位人员错开
        int n = monthRest == null || monthRest < 0 ? 4 : monthRest;
        if (n <= 0) {
            return true;
        }
        int dayCount = daysInMonth(year, month);
        int stride = Math.max(1, (dayCount + n - 1) / n);
        int offset = personCount <= 0 ? 0 : personIndex % stride;
        return (day - 1 - offset) % stride != 0 || day <= offset;
    }

    // ---------------------------------------------------------------- 运行岗轮转

    /** 班次块大小：一个人连续（累计出勤）上同一班次多少天后轮到下一个班次。越大倒班越少，月度均等性越弱 */
    public static final int DEFAULT_SHIFT_BLOCK_SIZE = 5;
    /** 生成当月时参考上月最后多少天的排班（连续上班 / 跨月周休 / 上次班次 / 轮转相位） */
    public static final int DEFAULT_CARRY_OVER_DAYS = 7;
    /** CYCLE 相位的全局锚点（2024-01-01 周一）。用 epochDay 而不是「本月第几天」，月初才不会重置相位 */
    private static final long CYCLE_ANCHOR_EPOCH = java.time.LocalDate.of(2024, 1, 1).toEpochDay();

    /**
     * 跨月连续版「该人按规则是否应该上班」。
     * 与 {@link #ruleWorkOn} 的差别：CYCLE 用全局 epochDay 计算轮转相位，
     * 因此「上二休一」在上月 30 号休、本月 1 号继续按相位走，不会每月 1 号从头开始。
     */
    public static boolean ruleWorkOnDate(String ruleType, Integer cycleWork, Integer cycleRest,
                                         Integer monthRest, String restWeekdays,
                                         java.time.LocalDate date, int personIndex, int personCount) {
        String t = ruleType == null ? RULE_MONTH_REST : ruleType;
        if (RULE_WEEKEND.equals(t)) {
            java.util.List<Integer> days = parseWeekdays(
                    restWeekdays == null || restWeekdays.isBlank() ? "6,7" : restWeekdays);
            return !days.contains(date.getDayOfWeek().getValue());
        }
        if (RULE_CYCLE.equals(t)) {
            int w = cycleWork == null || cycleWork < 1 ? 5 : cycleWork;
            int r = cycleRest == null || cycleRest < 0 ? 2 : cycleRest;
            int len = w + r;
            if (len <= 0) {
                return true;
            }
            int offset = personCount <= 0 ? 0 : (personIndex * len) / personCount;
            long phase = Math.floorMod(date.toEpochDay() - CYCLE_ANCHOR_EPOCH + offset, (long) len);
            return phase < w;
        }
        int n = monthRest == null || monthRest < 0 ? 4 : monthRest;
        if (n <= 0) {
            return true;
        }
        int dayCount = date.lengthOfMonth();
        int day = date.getDayOfMonth();
        int stride = Math.max(1, (dayCount + n - 1) / n);
        int offset = personCount <= 0 ? 0 : personIndex % stride;
        return (day - 1 - offset) % stride != 0 || day <= offset;
    }

    /** 版本动作 */
    public static final String ACTION_SAVE = "SAVE";
    public static final String ACTION_CONFIRM = "CONFIRM";
    public static final String ACTION_ROLLBACK = "ROLLBACK";
    public static final String ACTION_CLEAR = "CLEAR";

    public static final Map<String, String> ACTION_LABELS = new LinkedHashMap<>();

    static {
        ACTION_LABELS.put(ACTION_SAVE, "保存");
        ACTION_LABELS.put(ACTION_CONFIRM, "确认");
        ACTION_LABELS.put(ACTION_ROLLBACK, "回滚");
        ACTION_LABELS.put(ACTION_CLEAR, "清空");
    }

    public static final Map<String, String> SOURCE_LABELS = new LinkedHashMap<>();

    static {
        SOURCE_LABELS.put(SOURCE_AUTO, "自动生成");
        SOURCE_LABELS.put(SOURCE_MANUAL, "手工调整");
    }

    // ---------------------------------------------------------------- 默认约束

    /** 连续上班上限（天），0 表示不限制 */
    public static final int DEFAULT_MAX_CONTINUOUS = 6;
    /** 每周休息下限（天），0 表示不校验 */
    public static final int DEFAULT_WEEKLY_REST = 1;
    /** 一天最多上一班，硬规则 */
    public static final int MAX_SHIFT_PER_DAY = 1;

    /** 可用色板，前端班次维护里选 */
    public static final String[] COLORS = {"#409eff", "#67c23a", "#e6a23c", "#f56c6c", "#909399", "#8e6ee6"};

    public static String actionLabel(String code) {
        return ACTION_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    /** "2026-11-03" 这类请假日期文本里是否包含某天 */
    public static boolean isOnLeave(String leaveDates, int year, int month, int day) {
        if (leaveDates == null || leaveDates.isBlank()) {
            return false;
        }
        String target = String.format("%04d-%02d-%02d", year, month, day);
        for (String part : leaveDates.split("[,，;；\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            String v = part.trim();
            // 允许只写「11-03」这种省年份的写法
            if (v.equals(target) || v.equals(String.format("%02d-%02d", month, day))) {
                return true;
            }
        }
        return false;
    }

    public static final int MIN_YEAR = 1900;
    public static final int MAX_YEAR = 2999;

    /** 接口入口统一取年份：未传默认当年，显式非法（0、负数、超出合理范围）一律 1001，不再静默回落 */
    public static int requireYear(Integer year) {
        int y = year == null ? java.time.LocalDate.now().getYear() : year;
        if (y < MIN_YEAR || y > MAX_YEAR) {
            throw BizException.param("年份不合法：" + y + "（应在 " + MIN_YEAR + "-" + MAX_YEAR + " 之间）");
        }
        return y;
    }

    /** 接口入口统一取月份：未传默认当月，显式非法（0、13 等）一律 1001，不再静默钳制 */
    public static int requireMonth(Integer month) {
        int m = month == null ? java.time.LocalDate.now().getMonthValue() : month;
        if (m < 1 || m > 12) {
            throw BizException.param("月份不合法：" + m + "（应为 1-12）");
        }
        return m;
    }

    /** @deprecated 请使用 {@link #requireMonth(Integer)}；保留旧名兼容，显式非法值不再静默回落/钳制 */
    @Deprecated
    public static int clampMonth(Integer month) {
        return requireMonth(month);
    }

    /** 当月天数：先校验年月，避免非法入参抛 DateTimeException 变成 500 */
    public static int daysInMonth(int year, int month) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw BizException.param("年份不合法：" + year + "（应在 " + MIN_YEAR + "-" + MAX_YEAR + " 之间）");
        }
        if (month < 1 || month > 12) {
            throw BizException.param("月份不合法：" + month + "（应为 1-12）");
        }
        return java.time.YearMonth.of(year, month).lengthOfMonth();
    }
}

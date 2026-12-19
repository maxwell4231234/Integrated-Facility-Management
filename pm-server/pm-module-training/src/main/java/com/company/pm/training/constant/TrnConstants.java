package com.company.pm.training.constant;

import com.company.pm.common.exception.BizException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 培训模块常量。
 *
 * 口径：一条 trn_plan = 一个年度培训计划（一个主题）；
 * 一条 trn_record = 该计划的一次实际实施（一个计划允许多次，例如分两批培训）。
 * 「已实施」的判定 = 该计划下至少有 1 条实施记录。
 */
public final class TrnConstants {

    private TrnConstants() {
    }

    public static final String MODULE = "training";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_ATTACHMENTS = MODULE + ".attachments";
    public static final String SUB_PLANS = MODULE + ".plans";
    public static final String SUB_RECORDS = MODULE + ".records";

    // ---------------------------------------------------------------- 培训形式

    public static final String FORM_CENTER = "CENTER";
    public static final String FORM_ONSITE = "ONSITE";
    public static final String FORM_ONLINE = "ONLINE";

    public static final Map<String, String> FORMS = new LinkedHashMap<>();

    static {
        FORMS.put(FORM_CENTER, "集中授课");
        FORMS.put(FORM_ONSITE, "现场实操");
        FORMS.put(FORM_ONLINE, "线上学习");
    }

    // ---------------------------------------------------------------- 计划状态

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String STATUS_CLOSED = "CLOSED";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_DRAFT, "草稿");
        STATUS_LABELS.put(STATUS_PUBLISHED, "已发布");
        STATUS_LABELS.put(STATUS_CLOSED, "已关闭");
    }

    // ---------------------------------------------------------------- 培训周期（年度培训计划矩阵用）

    /** 月度：起始月起每月一次 */
    public static final String CYCLE_MONTH = "MONTH";
    /** 季度：起始月、+3、+6、+9 各一次 */
    public static final String CYCLE_QUARTER = "QUARTER";
    /** 半年：起始月、+6 各一次 */
    public static final String CYCLE_HALF = "HALF";
    /** 年度：只在起始月一次 */
    public static final String CYCLE_YEAR = "YEAR";

    public static final Map<String, String> CYCLES = new LinkedHashMap<>();

    static {
        CYCLES.put(CYCLE_MONTH, "月度");
        CYCLES.put(CYCLE_QUARTER, "季度");
        CYCLES.put(CYCLE_HALF, "半年");
        CYCLES.put(CYCLE_YEAR, "年度");
    }

    // ---------------------------------------------------------------- 每月培训状态（矩阵格子三色）

    /** 完成（绿） */
    public static final String TRACK_DONE = "DONE";
    /** 待开始（蓝） */
    public static final String TRACK_PENDING = "PENDING";
    /** 逾期（黄） */
    public static final String TRACK_OVERDUE = "OVERDUE";

    public static final Map<String, String> TRACKS = new LinkedHashMap<>();

    static {
        TRACKS.put(TRACK_DONE, "完成");
        TRACKS.put(TRACK_PENDING, "待开始");
        TRACKS.put(TRACK_OVERDUE, "逾期");
    }

    // ---------------------------------------------------------------- 附件

    /** 附件归属：计划（课件）/ 实施记录（签到表、照片） */
    public static final String OWNER_PLAN = "PLAN";
    public static final String OWNER_RECORD = "RECORD";

    public static final Map<String, String> ATTACH_KINDS = new LinkedHashMap<>();

    static {
        ATTACH_KINDS.put("material", "培训课件");
        ATTACH_KINDS.put("sign", "签到表");
        ATTACH_KINDS.put("photo", "现场照片");
        ATTACH_KINDS.put("other", "其他资料");
    }

    public static final String DEFAULT_KIND = "other";

    // ---------------------------------------------------------------- 工具方法

    public static String formLabel(String code) {
        return FORMS.getOrDefault(code, code == null ? "" : code);
    }

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static boolean isForm(String code) {
        return code != null && FORMS.containsKey(code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    public static boolean isKind(String code) {
        return code != null && ATTACH_KINDS.containsKey(code);
    }

    /**
     * Excel 里的形式写法归一：「集中」「集中授课」「课堂」都算集中授课。
     * 识别不到默认集中授课（物业培训以集中为主）。
     */
    public static String normalizeForm(String text) {
        if (text == null || text.isBlank()) {
            return FORM_CENTER;
        }
        String s = text.trim();
        if (FORMS.containsKey(s)) {
            return s;
        }
        if (s.contains("线上") || s.contains("网络") || s.contains("视频")) {
            return FORM_ONLINE;
        }
        if (s.contains("现场") || s.contains("实操") || s.contains("演练")) {
            return FORM_ONSITE;
        }
        return FORM_CENTER;
    }

    /** 年度合法区间（与排班年份口径一致）；导入/统计显式校验，非法入参 1001 而非静默落库 */
    public static final int MIN_YEAR = 1900;
    public static final int MAX_YEAR = 2999;

    public static int requireYear(Integer year) {
        int y = year == null ? LocalDate.now().getYear() : year;
        if (y < MIN_YEAR || y > MAX_YEAR) {
            throw BizException.param("年度不合法：" + y + "（应在 " + MIN_YEAR + "-" + MAX_YEAR + " 之间）");
        }
        return y;
    }

    /** 计划月份：1-12，超范围钳制 */
    public static int clampMonth(Integer month) {
        if (month == null || month < 1) {
            return 1;
        }
        return Math.min(month, 12);
    }

    /** 中文月份写法 → 数字；识别不到返回 0。按长度倒序匹配，保证「十二」不被「二」抢走。 */
    private static final Map<String, Integer> CN_MONTH = new LinkedHashMap<>();

    static {
        CN_MONTH.put("十二", 12);
        CN_MONTH.put("十一", 11);
        CN_MONTH.put("十", 10);
        CN_MONTH.put("一", 1);
        CN_MONTH.put("二", 2);
        CN_MONTH.put("三", 3);
        CN_MONTH.put("四", 4);
        CN_MONTH.put("五", 5);
        CN_MONTH.put("六", 6);
        CN_MONTH.put("七", 7);
        CN_MONTH.put("八", 8);
        CN_MONTH.put("九", 9);
    }

    public static int chineseMonth(String text) {
        if (text == null) {
            return 0;
        }
        String s = text.trim();
        for (Map.Entry<String, Integer> e : CN_MONTH.entrySet()) {
            if (s.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return 0;
    }

    /** 「3 月」这类展示文本 */
    public static String monthLabel(Integer month) {
        return month == null || month < 1 || month > 12 ? "" : month + "月";
    }

    public static List<String> formCodes() {
        return new ArrayList<>(FORMS.keySet());
    }

    // ---------------------------------------------------------------- 周期相关

    public static String cycleLabel(String code) {
        return CYCLES.getOrDefault(code, cultureCode(code));
    }

    public static boolean isCycle(String code) {
        return code != null && CYCLES.containsKey(code);
    }

    public static String cycleOrDefault(String code) {
        return isCycle(code) ? code : CYCLE_YEAR;
    }

    public static String trackLabel(String code) {
        return TRACKS.getOrDefault(code, cultureCode(code));
    }

    public static boolean isTrack(String code) {
        return code != null && TRACKS.containsKey(code);
    }

    private static String cultureCode(String code) {
        return code == null ? "" : code;
    }

    /**
     * 按「周期 + 起始月」推出该计划一年内落在哪几个月。
     * 例：季度 + 4 月 → [4, 7, 10]；半年 + 4 月 → [4, 10]；年度 + 5 月 → [5]；月度 + 9 月 → [9,10,11,12]。
     * 超出 12 月的直接丢掉（不折返到下一年，避免同一行出现两次同月）。
     *
     * <p>现在排期以 {@code trn_plan.months} 为准，这里只给老数据兜底。
     */
    public static List<Integer> monthsOf(String cycle, Integer startMonth) {
        int start = clampMonth(startMonth);
        String c = cycleOrDefault(cycle);
        int step;
        switch (c) {
            case CYCLE_MONTH:
                step = 1;
                break;
            case CYCLE_QUARTER:
                step = 3;
                break;
            case CYCLE_HALF:
                step = 6;
                break;
            default:
                step = 12;
                break;
        }
        List<Integer> months = new ArrayList<>();
        for (int m = start; m <= 12; m += step) {
            months.add(m);
        }
        return months;
    }

    // ---------------------------------------------------------------- 培训月份（多个月，如 3、9 月）

    /** 去重 + 排序 + 只留 1-12 */
    public static List<Integer> normMonths(Collection<Integer> months) {
        List<Integer> out = new ArrayList<>();
        if (months == null) {
            return out;
        }
        for (Integer m : months) {
            if (m == null) {
                continue;
            }
            int v = clampMonth(m);
            if (!out.contains(v)) {
                out.add(v);
            }
        }
        Collections.sort(out);
        return out;
    }

    /** 「3,9」→ [3, 9] */
    public static List<Integer> parseMonths(String csv) {
        List<Integer> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        for (String part : csv.split("[,，、\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                int v = Integer.parseInt(part.trim());
                if (v >= 1 && v <= 12 && !out.contains(v)) {
                    out.add(v);
                }
            } catch (NumberFormatException ignore) {
                // 脏数据跳过
            }
        }
        Collections.sort(out);
        return out;
    }

    /** [3, 9] → "3,9"（存库用） */
    public static String joinMonths(Collection<Integer> months) {
        List<Integer> list = normMonths(months);
        StringBuilder sb = new StringBuilder();
        for (Integer m : list) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(m);
        }
        return sb.toString();
    }

    /** [3, 9] → "3、9 月"（展示 / 导出用） */
    public static String monthsLabel(Collection<Integer> months) {
        List<Integer> list = normMonths(months);
        if (list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Integer m : list) {
            if (sb.length() > 0) {
                sb.append('、');
            }
            sb.append(m);
        }
        return sb.append(" 月").toString();
    }

    /**
     * 计划实际排期的月份：优先用 {@code months} 列，
     * 老数据（该列为空）回退到「周期 + 起始月」，再没有就至少给一个月。
     */
    public static List<Integer> planMonths(String monthsCsv, String cycle, Integer startMonth) {
        List<Integer> parsed = parseMonths(monthsCsv);
        if (!parsed.isEmpty()) {
            return parsed;
        }
        return monthsOf(cycle, startMonth);
    }
}

package com.company.pm.maintenance.constant;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 维保模块常量。
 *
 * 关键约定：一条 mnt_work = 一次作业。年度维保计划、月度维保计划、现场登记
 * 都读同一批数据，不会出现两份计划打架的情况。
 */
public final class MntConstants {

    private MntConstants() {
    }

    public static final String MODULE = "maintenance";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_ITEMS = MODULE + ".items";
    public static final String SUB_REPORTS = MODULE + ".reports";
    public static final String SUB_REPORT_TEMPLATES = MODULE + ".reportTemplates";
    public static final String SUB_SCHEDULE = MODULE + ".schedule";
    public static final String SUB_WORKS = MODULE + ".works";
    public static final String SUB_WORK_ATTACHMENTS = MODULE + ".workAttachments";

    // ---------------------------------------------------------------- 系统分类

    /** 11 类系统，顺序即前端下拉顺序 */
    public static final Map<String, String> SYSTEMS = new LinkedHashMap<>();

    static {
        SYSTEMS.put("HVAC", "暖通空调");
        SYSTEMS.put("PLUMBING", "给排水系统");
        SYSTEMS.put("ELECTRIC", "电气系统");
        SYSTEMS.put("FIRE", "消防系统");
        SYSTEMS.put("ELEVATOR", "电梯系统");
        SYSTEMS.put("WEAK_CURRENT", "弱电智能化");
        SYSTEMS.put("BUILDING", "建筑本体");
        SYSTEMS.put("GAS", "燃气系统");
        SYSTEMS.put("KITCHEN", "厨房排油烟");
        SYSTEMS.put("SPECIAL", "特种设备");
        SYSTEMS.put("OTHER", "其他");
    }

    // ---------------------------------------------------------------- 执行方式

    public static final String MODE_SELF = "SELF";
    public static final String MODE_OUT = "OUT";

    public static final Map<String, String> MODES = new LinkedHashMap<>();

    static {
        MODES.put(MODE_SELF, "自维保");
        MODES.put(MODE_OUT, "委外维保");
    }

    // ---------------------------------------------------------------- 周期

    public static final String CYCLE_HALF = "HALF";
    public static final String CYCLE_MONTH = "MONTH";
    public static final String CYCLE_QUARTER = "QUARTER";
    public static final String CYCLE_HALF_YEAR = "HALF_YEAR";
    public static final String CYCLE_YEAR = "YEAR";

    /** 周期 → 中文名 */
    public static final Map<String, String> CYCLE_LABELS = new LinkedHashMap<>();
    /** 周期 → 月间隔（半月固定按 15 天递推，间隔记 0） */
    public static final Map<String, Integer> CYCLE_STEP = new LinkedHashMap<>();

    static {
        CYCLE_LABELS.put(CYCLE_HALF, "半月");
        CYCLE_LABELS.put(CYCLE_MONTH, "月度");
        CYCLE_LABELS.put(CYCLE_QUARTER, "季度");
        CYCLE_LABELS.put(CYCLE_HALF_YEAR, "半年");
        CYCLE_LABELS.put(CYCLE_YEAR, "年度");

        CYCLE_STEP.put(CYCLE_HALF, 0);
        CYCLE_STEP.put(CYCLE_MONTH, 1);
        CYCLE_STEP.put(CYCLE_QUARTER, 3);
        CYCLE_STEP.put(CYCLE_HALF_YEAR, 6);
        CYCLE_STEP.put(CYCLE_YEAR, 12);
    }

    /** 默认基准日（每月 12 号） */
    public static final int DEFAULT_ANCHOR = 12;
    public static final int DEFAULT_START_MONTH = 1;

    /**
     * 导入时识别周期的关键字。顺序敏感：长词在前，
     * 否则「半月」会被识别成「月」、「半年」会被识别成「年」。
     */
    private static final String[][] CYCLE_TOKENS = {
            {"半月", CYCLE_HALF},
            {"半年", CYCLE_HALF_YEAR},
            {"季度", CYCLE_QUARTER},
            {"年度", CYCLE_YEAR},
            {"季", CYCLE_QUARTER},
            {"年", CYCLE_YEAR},
            {"月", CYCLE_MONTH},
    };

    // ---------------------------------------------------------------- 状态

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_DONE = "DONE";
    public static final String STATUS_DELAY = "DELAY";
    public static final String STATUS_CANCEL = "CANCEL";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_PENDING, "未完成");
        STATUS_LABELS.put(STATUS_DONE, "已完成");
        STATUS_LABELS.put(STATUS_DELAY, "延期");
        STATUS_LABELS.put(STATUS_CANCEL, "取消");
    }

    // ---------------------------------------------------------------- 作业状态机

    /**
     * 作业状态流转表：源状态 → 允许到达的目标状态。
     * PENDING → DONE / DELAY / CANCEL；DELAY → DONE / CANCEL / PENDING；
     * DONE → PENDING（仅撤销）；CANCEL → PENDING（仅撤销）。
     * 目标与源相同不算流转（保存不改状态时直接放行）。
     */
    public static final Map<String, List<String>> WORK_TRANSITIONS = new LinkedHashMap<>();

    /** 作业日志动作：完成 / 延期 / 撤销 / 保存 / 取消 */
    public static final String WORK_ACT_COMPLETE = "COMPLETE";
    public static final String WORK_ACT_DELAY = "DELAY";
    public static final String WORK_ACT_UNDO = "UNDO";
    public static final String WORK_ACT_SAVE = "SAVE";
    public static final String WORK_ACT_CANCEL = "CANCEL";

    public static final Map<String, String> WORK_ACTION_LABELS = new LinkedHashMap<>();

    static {
        WORK_TRANSITIONS.put(STATUS_PENDING, List.of(STATUS_DONE, STATUS_DELAY, STATUS_CANCEL));
        WORK_TRANSITIONS.put(STATUS_DELAY, List.of(STATUS_DONE, STATUS_CANCEL, STATUS_PENDING));
        WORK_TRANSITIONS.put(STATUS_DONE, List.of(STATUS_PENDING));
        WORK_TRANSITIONS.put(STATUS_CANCEL, List.of(STATUS_PENDING));

        WORK_ACTION_LABELS.put(WORK_ACT_COMPLETE, "完成");
        WORK_ACTION_LABELS.put(WORK_ACT_DELAY, "延期");
        WORK_ACTION_LABELS.put(WORK_ACT_UNDO, "撤销");
        WORK_ACTION_LABELS.put(WORK_ACT_SAVE, "保存");
        WORK_ACTION_LABELS.put(WORK_ACT_CANCEL, "取消");
    }

    /** 状态是否允许从 from 流转到 to（null / 未知状态 / 相同状态一律 false） */
    public static boolean canTransit(String from, String to) {
        if (from == null || to == null) {
            return false;
        }
        return WORK_TRANSITIONS.getOrDefault(from, List.of()).contains(to);
    }

    public static String workActionLabel(String code) {
        return WORK_ACTION_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    // ---------------------------------------------------------------- 维保报告

    public static final String REPORT_DRAFT = "DRAFT";
    public static final String REPORT_DONE = "DONE";

    public static final Map<String, String> REPORT_STATUS_LABELS = new LinkedHashMap<>();

    static {
        REPORT_STATUS_LABELS.put(REPORT_DRAFT, "草稿");
        REPORT_STATUS_LABELS.put(REPORT_DONE, "已定稿");
    }

    public static String reportStatusLabel(String code) {
        return REPORT_STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    // ---------------------------------------------------------------- 检查项结果

    /** 检查项结果：存储用英文枚举，展示用中文 */
    public static final String RESULT_OK = "OK";
    public static final String RESULT_NG = "NG";
    public static final String RESULT_NA = "NA";

    /** 未填结果时打印出来的空白格，与纸质表一致 */
    public static final String RESULT_BLANK = "（　　）";

    public static final Map<String, String> REPORT_RESULT_LABELS = new LinkedHashMap<>();

    static {
        REPORT_RESULT_LABELS.put(RESULT_OK, "合格");
        REPORT_RESULT_LABELS.put(RESULT_NG, "不合格");
        REPORT_RESULT_LABELS.put(RESULT_NA, "不适用");
    }

    public static String reportResultLabel(String code) {
        if (code == null || code.isBlank()) {
            return RESULT_BLANK;
        }
        return REPORT_RESULT_LABELS.getOrDefault(code, code);
    }

    /** 结果代码是否合法（null 视为「未填」，也算合法） */
    public static boolean isValidResult(String code) {
        return code == null || code.isBlank() || REPORT_RESULT_LABELS.containsKey(code);
    }

    // ---------------------------------------------------------------- 附件

    public static final Map<String, String> ATTACH_KINDS = new LinkedHashMap<>();

    static {
        ATTACH_KINDS.put("photo", "现场照片");
        ATTACH_KINDS.put("report", "维保报告");
        ATTACH_KINDS.put("other", "其他资料");
    }

    // ---------------------------------------------------------------- 工具方法

    /** 从任意写法里取周期代码：「季度」「按季」「季○」都能识别，识别不到返回 null */
    public static String detectCycle(String text) {
        if (text == null) {
            return null;
        }
        String s = text.trim();
        if (s.isEmpty()) {
            return null;
        }
        for (String[] t : CYCLE_TOKENS) {
            if (s.startsWith(t[0])) {
                return t[1];
            }
        }
        return null;
    }

    public static String cycleLabel(String code) {
        return CYCLE_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String sysLabel(String code) {
        return SYSTEMS.getOrDefault(code, code == null ? "" : code);
    }

    public static String modeLabel(String code) {
        return MODES.getOrDefault(code, code == null ? "" : code);
    }

    public static boolean isCycle(String code) {
        return code != null && CYCLE_LABELS.containsKey(code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    /** 执行方式：Excel 里写「委外维保」「委外」都归一 */
    public static String normalizeMode(String text) {
        if (text == null) {
            return MODE_SELF;
        }
        String s = text.trim();
        if (s.contains("委外") || s.contains("外包")) {
            return MODE_OUT;
        }
        return MODE_SELF;
    }

    /** 所属系统：中文名或代码都能归一，无法识别归「其他」 */
    public static String normalizeSystem(String text) {
        if (text == null) {
            return "OTHER";
        }
        String s = text.trim();
        if (SYSTEMS.containsKey(s)) {
            return s;
        }
        for (Map.Entry<String, String> e : SYSTEMS.entrySet()) {
            if (e.getValue().equals(s) || (!s.isEmpty() && (e.getValue().contains(s) || s.contains(e.getValue())))) {
                return e.getKey();
            }
        }
        return "OTHER";
    }

    /**
     * 同月多次时的「上 / 中 / 下」标签。
     *
     * @param total 该月总次数
     * @param index 第几次，从 1 开始
     */
    public static String halfLabel(int total, int index) {
        if (total <= 1) {
            return "";
        }
        if (total == 2) {
            return index == 1 ? "上" : "下";
        }
        if (total == 3) {
            return index == 1 ? "上" : (index == 2 ? "中" : "下");
        }
        return "第" + index + "次";
    }

    /** 该周期在标准情况下（起始月=1）会落到哪些月，用于导入脏数据识别 */
    public static List<Integer> standardMonths(String cycle, int startMonth) {
        if (CYCLE_HALF.equals(cycle) || CYCLE_MONTH.equals(cycle)) {
            List<Integer> all = new ArrayList<>();
            for (int m = 1; m <= 12; m++) {
                all.add(m);
            }
            return all;
        }
        int step = CYCLE_STEP.getOrDefault(cycle, 1);
        int start = Math.max(1, Math.min(12, startMonth <= 0 ? 1 : startMonth));
        List<Integer> out = new ArrayList<>();
        for (int m = start; m <= 12; m += step) {
            out.add(m);
        }
        if (out.isEmpty()) {
            out.add(start);
        }
        return out;
    }

    /** 星期几中文，用于派工单打印 */
    public static String weekLabel(LocalDate d) {
        if (d == null) {
            return "";
        }
        return switch (d.getDayOfWeek()) {
            case MONDAY -> "周一";
            case TUESDAY -> "周二";
            case WEDNESDAY -> "周三";
            case THURSDAY -> "周四";
            case FRIDAY -> "周五";
            case SATURDAY -> "周六";
            case SUNDAY -> "周日";
        };
    }

    public static List<String> systemCodes() {
        return Collections.unmodifiableList(new ArrayList<>(SYSTEMS.keySet()));
    }

    /** 频次描述：半月 / 月度 / 季度 / 半年 / 年度（年度维保计划、导出格统一用这个口径） */
    public static String cycleShort(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        return switch (code) {
            case CYCLE_HALF -> "半月";
            case CYCLE_MONTH -> "月度";
            case CYCLE_QUARTER -> "季度";
            case CYCLE_HALF_YEAR -> "半年";
            case CYCLE_YEAR -> "年度";
            default -> "";
        };
    }

    /**
     * 计划周：该月第几周（1-7 日为第 1 周）。月度计划按周下达时用它排序与分组。
     */
    public static int weekOfMonth(LocalDate d) {
        if (d == null) {
            return 0;
        }
        // 月度计划固定 4 周：1-7 / 8-14 / 15-21 / 22-月末（月末不足一周也并入第 4 周）
        return Math.min(4, (d.getDayOfMonth() - 1) / 7 + 1);
    }

    /** 「第 2 周」 */
    public static String weekNoLabel(LocalDate d) {
        int n = weekOfMonth(d);
        return n == 0 ? "" : "第" + n + "周";
    }

    /** 「01.08–01.14」，跨月自动截到月末 */
    public static String weekRangeLabel(LocalDate d) {
        if (d == null) {
            return "";
        }
        int y = d.getYear();
        int m = d.getMonthValue();
        int len = YearMonth.of(y, m).lengthOfMonth();
        int start = (weekOfMonth(d) - 1) * 7 + 1;
        int end = weekOfMonth(d) >= 4 ? len : Math.min(start + 6, len);
        return String.format("%02d.%02d–%02d.%02d", m, start, m, end);
    }

    /** 导出时格子里的写法：月度○ / 季度○ / 半年○ / 年度○ / 半月○（可直接再导入） */
    public static String excelCell(String code) {
        String shortLabel = cycleShort(code);
        return shortLabel.isEmpty() ? "" : shortLabel + "○";
    }
}

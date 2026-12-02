package com.company.pm.project.constant;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工程施工模块常量。
 *
 * 口径：
 * - 一条 prj_project = 一个工程项目；prj_progress = 一次进度上报；prj_archive = 一份施工资料文件。
 * - status 只存流程态（待开工 / 施工中 / 暂停 / 已完工），「逾期」由 plan_end_date 与今天实时算，不落库
 *   （与合同模块同一思路：不点刷新也能看到逾期，refresh 只做落库）。
 * - progress 是冗余字段，永远等于最近一次 prj_progress.progress；上报只能递增，回退必须走管理密码并留痕。
 */
public final class PrjConstants {

    private PrjConstants() {
    }

    public static final String MODULE = "project";

    // ---------------------------------------------------------------- 类型

    public static final String TYPE_RENOVATE = "RENOVATE";
    public static final String TYPE_REPAIR = "REPAIR";
    public static final String TYPE_NEWBUILD = "NEWBUILD";
    public static final String TYPE_SUPPORT = "SUPPORT";

    public static final Map<String, String> TYPES = new LinkedHashMap<>();

    static {
        TYPES.put(TYPE_RENOVATE, "改造工程");
        TYPES.put(TYPE_REPAIR, "维修工程");
        TYPES.put(TYPE_NEWBUILD, "新建工程");
        TYPES.put(TYPE_SUPPORT, "配套工程");
    }

    // ---------------------------------------------------------------- 状态

    public static final String STATUS_PLANNING = "PLANNING";
    public static final String STATUS_DOING = "DOING";
    public static final String STATUS_PAUSED = "PAUSED";
    public static final String STATUS_DONE = "DONE";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_PLANNING, "待开工");
        STATUS_LABELS.put(STATUS_DOING, "施工中");
        STATUS_LABELS.put(STATUS_PAUSED, "暂停");
        STATUS_LABELS.put(STATUS_DONE, "已完工");
    }

    /** 允许手工切换的状态（DONE 只能由进度到 100 触发，避免绕过进度直接结项） */
    public static final List<String> MANUAL_STATUSES = List.of(STATUS_PLANNING, STATUS_DOING, STATUS_PAUSED);

    // ---------------------------------------------------------------- 施工资料

    public static final String CAT_SCHEME = "SCHEME";
    public static final String CAT_HIDDEN = "HIDDEN";
    public static final String CAT_COMPLETION = "COMPLETION";
    public static final String CAT_DRAWING = "DRAWING";
    public static final String CAT_OTHER = "OTHER";

    public static final Map<String, String> DOC_CATEGORIES = new LinkedHashMap<>();

    static {
        DOC_CATEGORIES.put(CAT_SCHEME, "施工方案");
        DOC_CATEGORIES.put(CAT_HIDDEN, "隐蔽验收记录");
        DOC_CATEGORIES.put(CAT_COMPLETION, "竣工资料");
        DOC_CATEGORIES.put(CAT_DRAWING, "施工图纸");
        DOC_CATEGORIES.put(CAT_OTHER, "其他资料");
    }

    /** 必备资料类别：缺任意一类即「资料不全」，列表与门户都按这个清单算缺口 */
    public static final List<String> REQUIRED_CATEGORIES =
            List.of(CAT_SCHEME, CAT_HIDDEN, CAT_COMPLETION, CAT_DRAWING);

    /** 进度长时间未更新的判定天数（默认 15 天进门户提醒） */
    public static final int STALE_DAYS = 15;

    /** 类型/状态/类别是否合法 */
    public static boolean isType(String code) {
        return code != null && TYPES.containsKey(code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    public static boolean isDocCategory(String code) {
        return code != null && DOC_CATEGORIES.containsKey(code);
    }

    public static String typeLabel(String code) {
        return TYPES.getOrDefault(code, code == null ? "" : code);
    }

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String docCategoryLabel(String code) {
        return DOC_CATEGORIES.getOrDefault(code, code == null ? "" : code);
    }

    /** 该类别是否属于必备资料 */
    public static boolean isRequiredCategory(String code) {
        return REQUIRED_CATEGORIES.contains(code);
    }

    // ---------------------------------------------------------------- 判定

    /**
     * 是否逾期：有计划完工日、已过今天、且未完工。
     * 已完工的项目即使晚于计划也不算「逾期」——那是「延期完工」，由实际完工日与计划日比较体现。
     */
    public static boolean overdue(String status, LocalDate planEndDate, LocalDate today) {
        if (STATUS_DONE.equals(status) || planEndDate == null) {
            return false;
        }
        LocalDate d = today == null ? LocalDate.now() : today;
        return planEndDate.isBefore(d);
    }

    /** 逾期天数（未逾期返回 0） */
    public static int overdueDays(String status, LocalDate planEndDate, LocalDate today) {
        if (!overdue(status, planEndDate, today)) {
            return 0;
        }
        LocalDate d = today == null ? LocalDate.now() : today;
        return (int) ChronoUnit.DAYS.between(planEndDate, d);
    }

    /**
     * 进度是否长期未更新：未完工、已开工（或有计划完工日）且最近上报日距今超过 staleDays。
     * 从未上报过的，按「开工日（没有则创建日）」起算。
     */
    public static boolean stale(String status, LocalDate lastReportDate, LocalDate startDate,
                                LocalDate fallback, LocalDate today) {
        if (STATUS_DONE.equals(status)) {
            return false;
        }
        LocalDate base = lastReportDate != null ? lastReportDate : (startDate != null ? startDate : fallback);
        if (base == null) {
            return false;
        }
        LocalDate d = today == null ? LocalDate.now() : today;
        return ChronoUnit.DAYS.between(base, d) > STALE_DAYS;
    }

    /** 距上次上报的天数（没有上报记录时返回 null） */
    public static Integer daysSinceReport(LocalDate lastReportDate, LocalDate today) {
        if (lastReportDate == null) {
            return null;
        }
        LocalDate d = today == null ? LocalDate.now() : today;
        return (int) ChronoUnit.DAYS.between(lastReportDate, d);
    }

    /** 施工区间展示：2026-03-01 ~ 2026-09-30；缺失端用「待定」 */
    public static String rangeLabel(LocalDate start, LocalDate end) {
        String s = start == null ? "待定" : start.toString();
        String e = end == null ? "待定" : end.toString();
        return s + " ~ " + e;
    }
}

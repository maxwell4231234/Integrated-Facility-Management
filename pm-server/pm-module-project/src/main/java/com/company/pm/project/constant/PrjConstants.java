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
 * - status 只存流程态（规划中 / 招标中 / 准备中 / 施工中 / 已完工 / 已验收），「逾期」由 plan_end_date 与今天实时算，不落库
 *   （与合同模块同一思路：不点刷新也能看到逾期，refresh 只做落库）。
 * - progress 是冗余字段，永远等于最近一次 prj_progress.progress；上报只能递增，回退必须走管理密码并留痕。
 */
public final class PrjConstants {

    private PrjConstants() {
    }

    public static final String MODULE = "project";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_PROJECTS = MODULE + ".projects";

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

    /** 规划中 */
    public static final String STATUS_PLANNING = "PLANNING";
    /** 招标中 */
    public static final String STATUS_BIDDING = "BIDDING";
    /** 准备中 */
    public static final String STATUS_PREPARING = "PREPARING";
    /** 施工中 */
    public static final String STATUS_DOING = "DOING";
    /** 已完工 */
    public static final String STATUS_DONE = "DONE";
    /** 已验收 */
    public static final String STATUS_ACCEPTED = "ACCEPTED";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_PLANNING, "规划中");
        STATUS_LABELS.put(STATUS_BIDDING, "招标中");
        STATUS_LABELS.put(STATUS_PREPARING, "准备中");
        STATUS_LABELS.put(STATUS_DOING, "施工中");
        STATUS_LABELS.put(STATUS_DONE, "已完工");
        STATUS_LABELS.put(STATUS_ACCEPTED, "已验收");
    }

    /** 终态：已完工 / 已验收。不再参与逾期与停滞判定，也不计入「未完工」口径 */
    public static final List<String> CLOSED_STATUSES = List.of(STATUS_DONE, STATUS_ACCEPTED);

    /** 允许手工切换的状态（六个都能手选；进度上报到 100 仍会自动置「已完工」） */
    public static final List<String> MANUAL_STATUSES =
            List.of(STATUS_PLANNING, STATUS_BIDDING, STATUS_PREPARING, STATUS_DOING, STATUS_DONE, STATUS_ACCEPTED);

    /** 施工前的三个前置状态，进度一旦大于 0 就自动进入施工中 */
    public static final List<String> PRE_START_STATUSES =
            List.of(STATUS_PLANNING, STATUS_BIDDING, STATUS_PREPARING);

    // ---------------------------------------------------------------- 施工资料

    public static final String CAT_SCHEME = "SCHEME";
    public static final String CAT_HIDDEN = "HIDDEN";
    public static final String CAT_COMPLETION = "COMPLETION";
    public static final String CAT_DRAWING = "DRAWING";
    public static final String CAT_OTHER = "OTHER";
    /** 工程清单（工程量清单 / 报价清单），单独一档，不参与「资料完整性」判定 */
    public static final String CAT_BOQ = "BOQ";

    public static final Map<String, String> DOC_CATEGORIES = new LinkedHashMap<>();

    static {
        DOC_CATEGORIES.put(CAT_SCHEME, "施工方案");
        DOC_CATEGORIES.put(CAT_HIDDEN, "隐蔽验收记录");
        DOC_CATEGORIES.put(CAT_COMPLETION, "竣工资料");
        DOC_CATEGORIES.put(CAT_DRAWING, "施工图纸");
        DOC_CATEGORIES.put(CAT_OTHER, "其他资料");
        DOC_CATEGORIES.put(CAT_BOQ, "工程清单");
    }

    /** 必备资料类别：缺任意一类即「资料不全」，列表与门户都按这个清单算缺口 */
    public static final List<String> REQUIRED_CATEGORIES =
            List.of(CAT_SCHEME, CAT_HIDDEN, CAT_COMPLETION, CAT_DRAWING);

    /** 进度长时间未更新的判定天数（默认 15 天进门户提醒） */
    public static final int STALE_DAYS = 15;

    /** 非终态的手工推进顺序：只能向后不能倒退 */
    public static final Map<String, Integer> STATUS_RANK = new LinkedHashMap<>();

    static {
        STATUS_RANK.put(STATUS_PLANNING, 0);
        STATUS_RANK.put(STATUS_BIDDING, 1);
        STATUS_RANK.put(STATUS_PREPARING, 2);
        STATUS_RANK.put(STATUS_DOING, 3);
        STATUS_RANK.put(STATUS_DONE, 4);
        STATUS_RANK.put(STATUS_ACCEPTED, 5);
    }

    /**
     * 统一状态机：返回 from → to 在指定触发下是否合法。
     *
     * <ul>
     *   <li>{@code manual}（编辑页手工改状态）：非终态只能按 规划→招标→准备→施工 向前推进；
     *       任意非终态可手工置已完工/已验收（进度同步 100%）；已完工仅可再升为已验收；已验收为终态不可降。</li>
     *   <li>{@code progress}（普通进度上报）：只能前进；已完工/已验收保持；不可由终态退回。</li>
     *   <li>{@code adjust}（管理密码进度回退）：已验收终态不可回退；已完工可退回施工中；其余前进保持。</li>
     * </ul>
     */
    public static boolean canTransit(String from, String to, String trigger) {
        if (from == null || to == null || from.equals(to)) {
            return true;
        }
        if (!isStatus(to)) {
            return false;
        }
        if ("manual".equals(trigger)) {
            if (STATUS_ACCEPTED.equals(from)) {
                return false;
            }
            if (STATUS_DONE.equals(from)) {
                return STATUS_ACCEPTED.equals(to);
            }
            if (isClosed(to)) {
                return true;
            }
            return STATUS_RANK.getOrDefault(to, -1) >= STATUS_RANK.getOrDefault(from, 99);
        }
        if ("progress".equals(trigger) || "adjust".equals(trigger)) {
            if (STATUS_ACCEPTED.equals(from)) {
                return STATUS_ACCEPTED.equals(to);
            }
            if (STATUS_DONE.equals(from)) {
                return STATUS_DONE.equals(to)
                        || ("adjust".equals(trigger) && STATUS_DOING.equals(to));
            }
            if (STATUS_DOING.equals(from)) {
                return STATUS_DOING.equals(to) || STATUS_DONE.equals(to);
            }
            if (isPreStart(from)) {
                return isPreStart(to) || STATUS_DOING.equals(to) || STATUS_DONE.equals(to);
            }
        }
        return false;
    }

    /** 类型/状态/类别是否合法 */
    public static boolean isType(String code) {
        return code != null && TYPES.containsKey(code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    /** 是否终态（已完工 / 已验收） */
    public static boolean isClosed(String status) {
        return status != null && CLOSED_STATUSES.contains(status);
    }

    /** 是否施工前状态（规划中 / 招标中 / 准备中） */
    public static boolean isPreStart(String status) {
        return status != null && PRE_START_STATUSES.contains(status);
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
        if (isClosed(status) || planEndDate == null) {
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
        if (isClosed(status)) {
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

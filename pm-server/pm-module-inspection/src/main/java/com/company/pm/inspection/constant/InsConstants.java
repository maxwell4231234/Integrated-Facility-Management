package com.company.pm.inspection.constant;

import com.company.pm.common.base.ModuleCode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 点检模块常量：类型 / 状态 / 周期 / 动作 / 错误码。
 *
 * <p>口径与方案稿 §4.1 一一对应。这里只放「字符串码 + 中文标签 + 合法性判断」，
 * 周期计算与时间窗放在 {@code support.InsCycleCalculator}，判定放在
 * {@code support.InsJudgeEngine} —— 常量类不掺业务逻辑，方便单测。
 *
 * <p>错误码基址 13000（{@link ModuleCode#INSPECTION}），与其余 12 个模块不重叠。
 */
public final class InsConstants {

    private InsConstants() {
    }

    public static final String MODULE = "inspection";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_GROUPS = MODULE + ".groups";
    public static final String SUB_ISSUES = MODULE + ".issues";
    public static final String SUB_ITEMS = MODULE + ".items";
    public static final String SUB_JOBS = MODULE + ".jobs";
    public static final String SUB_MOBILE = MODULE + ".mobile";
    public static final String SUB_PHOTOS = MODULE + ".photos";
    public static final String SUB_PLANS = MODULE + ".plans";
    public static final String SUB_QR = MODULE + ".qr";
    public static final String SUB_RECORDS = MODULE + ".records";
    public static final String SUB_REPORTS = MODULE + ".reports";
    public static final String SUB_TASKS = MODULE + ".tasks";
    public static final String SUB_TEMPLATES = MODULE + ".templates";

    /** 二维码内容前缀：{@code IFM1|A|{assetId}|{hmac16}}，版本位留给后续换算法 */
    public static final String QR_PREFIX = "IFM1";
    /** 二维码目标类型：A=设备 */
    public static final String QR_TARGET_ASSET = "A";

    // ---------------------------------------------------------------- 项目类型

    public static final String ITEM_CHECK = "CHECK";
    public static final String ITEM_NUMBER = "NUMBER";
    public static final String ITEM_TEXT = "TEXT";
    public static final String ITEM_PHOTO = "PHOTO";
    public static final String ITEM_SINGLE = "SINGLE";
    public static final String ITEM_MULTI = "MULTI";

    /** 六种项目类型。COMBO 不做：「数值 + 强制拍照」由 photo_required 表达 */
    public static final Map<String, String> ITEM_TYPES = new LinkedHashMap<>();

    static {
        ITEM_TYPES.put(ITEM_CHECK, "勾选（正常/异常）");
        ITEM_TYPES.put(ITEM_NUMBER, "数值（带上下限）");
        ITEM_TYPES.put(ITEM_TEXT, "文本");
        ITEM_TYPES.put(ITEM_PHOTO, "拍照");
        ITEM_TYPES.put(ITEM_SINGLE, "单选");
        ITEM_TYPES.put(ITEM_MULTI, "多选");
    }

    // ---------------------------------------------------------------- 判定方式

    public static final String JUDGE_NORMAL = "NORMAL";
    public static final String JUDGE_RANGE = "RANGE";
    public static final String JUDGE_OPTION = "OPTION";
    public static final String JUDGE_NONE = "NONE";

    public static final Map<String, String> JUDGE_TYPES = new LinkedHashMap<>();

    static {
        JUDGE_TYPES.put(JUDGE_NORMAL, "无阈值判定");
        JUDGE_TYPES.put(JUDGE_RANGE, "数值区间");
        JUDGE_TYPES.put(JUDGE_OPTION, "选项合格项");
        JUDGE_TYPES.put(JUDGE_NONE, "不判定");
    }

    // ---------------------------------------------------------------- 明细判定结果

    /** 合格 */
    public static final String OK = "OK";
    /** 不合格 */
    public static final String NG = "NG";
    /** 不适用 / 未填且非必填 */
    public static final String NA = "NA";

    public static final Map<String, String> JUDGE_RESULTS = new LinkedHashMap<>();

    static {
        JUDGE_RESULTS.put(OK, "合格");
        JUDGE_RESULTS.put(NG, "不合格");
        JUDGE_RESULTS.put(NA, "不适用");
    }

    // ---------------------------------------------------------------- CHECK 勾选值

    /** 勾选「正常」 */
    public static final String CHECK_OK = "OK";
    /** 勾选「异常」 */
    public static final String CHECK_ABNORMAL = "ABNORMAL";

    // ---------------------------------------------------------------- 记录总体结果

    /** 记录全部明细合格 */
    public static final String RESULT_NORMAL = "NORMAL";
    /** 记录存在不合格明细 */
    public static final String RESULT_ABNORMAL = "ABNORMAL";

    public static final Map<String, String> RECORD_RESULTS = new LinkedHashMap<>();

    static {
        RECORD_RESULTS.put(RESULT_NORMAL, "正常");
        RECORD_RESULTS.put(RESULT_ABNORMAL, "异常");
    }

    // ---------------------------------------------------------------- 周期

    public static final String CYCLE_DAY = "DAY";
    public static final String CYCLE_WEEK = "WEEK";
    public static final String CYCLE_HALF_MONTH = "HALF_MONTH";
    public static final String CYCLE_MONTH = "MONTH";
    public static final String CYCLE_QUARTER = "QUARTER";
    public static final String CYCLE_CUSTOM_DAYS = "CUSTOM_DAYS";

    public static final Map<String, String> CYCLE_TYPES = new LinkedHashMap<>();

    static {
        CYCLE_TYPES.put(CYCLE_DAY, "每天");
        CYCLE_TYPES.put(CYCLE_WEEK, "每周指定几天");
        CYCLE_TYPES.put(CYCLE_HALF_MONTH, "每半月（1 号 / 16 号）");
        CYCLE_TYPES.put(CYCLE_MONTH, "每月指定日（1-28）");
        CYCLE_TYPES.put(CYCLE_QUARTER, "每季度首月指定日");
        CYCLE_TYPES.put(CYCLE_CUSTOM_DAYS, "每 N 天");
    }

    /** 月检允许的日期上限：29/30/31 会漏月，一律挡在 28 */
    public static final int MONTH_MAX_DAY = 28;

    // ---------------------------------------------------------------- 任务状态

    public static final String TASK_PENDING = "PENDING";
    public static final String TASK_DOING = "IN_PROGRESS";
    public static final String TASK_DONE = "DONE";
    public static final String TASK_TIMEOUT = "TIMEOUT";
    public static final String TASK_VOID = "VOID";

    public static final Map<String, String> TASK_STATUSES = new LinkedHashMap<>();

    static {
        TASK_STATUSES.put(TASK_PENDING, "待执行");
        TASK_STATUSES.put(TASK_DOING, "执行中");
        TASK_STATUSES.put(TASK_DONE, "已完成");
        TASK_STATUSES.put(TASK_TIMEOUT, "已超时");
        TASK_STATUSES.put(TASK_VOID, "已作废");
    }

    /** 允许提交记录的状态：待执行与执行中 */
    public static final Set<String> TASK_SUBMITTABLE = Set.of(TASK_PENDING, TASK_DOING);
    /** 允许转派 / 认领的状态 */
    public static final Set<String> TASK_ASSIGNABLE = Set.of(TASK_PENDING);
    /** 允许作废 / 释放的状态（已完成、已超时不参与，避免毁掉已完成记录） */
    public static final Set<String> TASK_CLOSABLE = Set.of(TASK_PENDING, TASK_DOING);

    // ---------------------------------------------------------------- 任务来源

    public static final String SOURCE_AUTO = "AUTO";
    public static final String SOURCE_MANUAL = "MANUAL";
    public static final String SOURCE_SUPPLEMENT = "SUPPLEMENT";
    public static final String SOURCE_CORRECT = "CORRECT";

    public static final Map<String, String> TASK_SOURCES = new LinkedHashMap<>();

    static {
        TASK_SOURCES.put(SOURCE_AUTO, "计划自动生成");
        TASK_SOURCES.put(SOURCE_MANUAL, "现场手工发起");
        TASK_SOURCES.put(SOURCE_SUPPLEMENT, "补录（P1）");
        TASK_SOURCES.put(SOURCE_CORRECT, "纠错补单");
    }

    // ---------------------------------------------------------------- 目标类型

    public static final String TARGET_ASSET = "ASSET";
    public static final String TARGET_CATEGORY = "CATEGORY";

    public static final Map<String, String> TARGET_TYPES = new LinkedHashMap<>();

    static {
        TARGET_TYPES.put(TARGET_ASSET, "单台设备");
        TARGET_TYPES.put(TARGET_CATEGORY, "设备分类（含子分类）");
    }

    // ---------------------------------------------------------------- 执行人类型

    public static final String ASSIGN_KEEPER = "KEEPER";
    public static final String ASSIGN_USER = "USER";
    public static final String ASSIGN_GROUP = "GROUP";

    public static final Map<String, String> ASSIGNEE_TYPES = new LinkedHashMap<>();

    static {
        ASSIGNEE_TYPES.put(ASSIGN_KEEPER, "设备责任人");
        ASSIGNEE_TYPES.put(ASSIGN_USER, "指定人员");
        ASSIGNEE_TYPES.put(ASSIGN_GROUP, "指定分组");
    }

    // ---------------------------------------------------------------- 任务日志动作

    public static final String ACT_CREATE = "CREATE";
    public static final String ACT_CLAIM = "CLAIM";
    public static final String ACT_TRANSFER = "TRANSFER";
    public static final String ACT_VOID = "VOID";
    public static final String ACT_START = "START";
    public static final String ACT_SUBMIT = "SUBMIT";
    public static final String ACT_TIMEOUT = "TIMEOUT";
    public static final String ACT_RELEASE = "RELEASE";
    /**
     * 修订记录（S4-07 新增，方案里的「八个动作」之外的第 9 个）。
     * 修订动的是<b>已完成的记录</b>，不记一笔就说不清「这条数据什么时候被谁改过」。
     */
    public static final String ACT_REVISE = "REVISE";

    public static final Map<String, String> TASK_ACTIONS = new LinkedHashMap<>();

    static {
        TASK_ACTIONS.put(ACT_CREATE, "生成");
        TASK_ACTIONS.put(ACT_CLAIM, "认领");
        TASK_ACTIONS.put(ACT_TRANSFER, "转派");
        TASK_ACTIONS.put(ACT_VOID, "作废");
        TASK_ACTIONS.put(ACT_START, "开始执行");
        TASK_ACTIONS.put(ACT_SUBMIT, "提交记录");
        TASK_ACTIONS.put(ACT_TIMEOUT, "判定超时");
        TASK_ACTIONS.put(ACT_RELEASE, "释放回待认领");
        TASK_ACTIONS.put(ACT_REVISE, "修订记录");
    }

    /** 作废原因：计划停用 / 设备停用或报废 / 人工作废 */
    public static final String VOID_PLAN_DISABLED = "PLAN_DISABLED";
    public static final String VOID_DEVICE_STATUS = "DEVICE_STATUS";
    public static final String VOID_MANUAL = "MANUAL";

    public static final Map<String, String> VOID_REASONS = new LinkedHashMap<>();

    static {
        VOID_REASONS.put(VOID_PLAN_DISABLED, "计划已停用");
        VOID_REASONS.put(VOID_DEVICE_STATUS, "设备停用或报废");
        VOID_REASONS.put(VOID_MANUAL, "人工作废");
    }

    // ---------------------------------------------------------------- 异常单

    public static final String ISSUE_OPEN = "OPEN";
    public static final String ISSUE_ACK = "ACK";
    public static final String ISSUE_PROCESSING = "PROCESSING";
    public static final String ISSUE_RESOLVED = "RESOLVED";
    public static final String ISSUE_CLOSED = "CLOSED";
    public static final String ISSUE_CANCELLED = "CANCELLED";

    public static final Map<String, String> ISSUE_STATUSES = new LinkedHashMap<>();

    static {
        ISSUE_STATUSES.put(ISSUE_OPEN, "待受理");
        ISSUE_STATUSES.put(ISSUE_ACK, "已受理");
        ISSUE_STATUSES.put(ISSUE_PROCESSING, "处理中");
        ISSUE_STATUSES.put(ISSUE_RESOLVED, "已处理");
        ISSUE_STATUSES.put(ISSUE_CLOSED, "已关闭");
        ISSUE_STATUSES.put(ISSUE_CANCELLED, "已取消");
    }

    /**
     * 状态机允许的流转：动作 → （源状态 → 目标状态）。
     * 用嵌套 map 而不是「动作→目标」的单层结构，是因为同一个动作在不同源状态下目标不同
     * （如 REJECT 只从 RESOLVED 回到 PROCESSING，CANCEL 可从三个状态出发）。
     */
    public static final Map<String, Map<String, String>> ISSUE_TRANSITIONS = new LinkedHashMap<>();

    /** 异常动作中文名（日志时间轴与审计用）。CREATE 只写日志、不在流转表里 */
    public static final String ISSUE_ACT_CREATE = "CREATE";
    public static final String ISSUE_ACT_ACK = "ACK";
    public static final String ISSUE_ACT_START = "START";
    public static final String ISSUE_ACT_RESOLVE = "RESOLVE";
    public static final String ISSUE_ACT_CLOSE = "CLOSE";
    public static final String ISSUE_ACT_REJECT = "REJECT";
    public static final String ISSUE_ACT_CANCEL = "CANCEL";

    public static final Map<String, String> ISSUE_ACTIONS = new LinkedHashMap<>();

    static {
        ISSUE_ACTIONS.put(ISSUE_ACT_CREATE, "建单");
        ISSUE_ACTIONS.put(ISSUE_ACT_ACK, "受理");
        ISSUE_ACTIONS.put(ISSUE_ACT_START, "开始处理");
        ISSUE_ACTIONS.put(ISSUE_ACT_RESOLVE, "处理完成");
        ISSUE_ACTIONS.put(ISSUE_ACT_CLOSE, "关闭");
        ISSUE_ACTIONS.put(ISSUE_ACT_REJECT, "退回重做");
        ISSUE_ACTIONS.put(ISSUE_ACT_CANCEL, "取消");
    }

    /** 升级作业打标时写的日志动作（P1 才发通知，这里只留痕） */
    public static final String ISSUE_ACT_ESCALATE = "ESCALATE";

    static {
        ISSUE_ACTIONS.put(ISSUE_ACT_ESCALATE, "超期升级");
    }

    static {
        // 受理：OPEN → ACK
        ISSUE_TRANSITIONS.put("ACK", Map.of(ISSUE_OPEN, ISSUE_ACK));
        // 开始处理：ACK → PROCESSING
        ISSUE_TRANSITIONS.put("START", Map.of(ISSUE_ACK, ISSUE_PROCESSING));
        // 处理完成：PROCESSING → RESOLVED
        ISSUE_TRANSITIONS.put("RESOLVE", Map.of(ISSUE_PROCESSING, ISSUE_RESOLVED));
        // 关闭（需 audit）：RESOLVED → CLOSED
        ISSUE_TRANSITIONS.put("CLOSE", Map.of(ISSUE_RESOLVED, ISSUE_CLOSED));
        // 退回：RESOLVED → PROCESSING，必须写原因
        ISSUE_TRANSITIONS.put("REJECT", Map.of(ISSUE_RESOLVED, ISSUE_PROCESSING));
        // 取消：OPEN / ACK / PROCESSING → CANCELLED
        Map<String, String> cancel = new LinkedHashMap<>();
        cancel.put(ISSUE_OPEN, ISSUE_CANCELLED);
        cancel.put(ISSUE_ACK, ISSUE_CANCELLED);
        cancel.put(ISSUE_PROCESSING, ISSUE_CANCELLED);
        ISSUE_TRANSITIONS.put("CANCEL", cancel);
    }

    /** 该动作能否从当前状态出发；能则返回目标状态，不能返回 null */
    public static String issueTargetStatus(String action, String fromStatus) {
        Map<String, String> from = ISSUE_TRANSITIONS.get(action);
        return from == null ? null : from.get(fromStatus);
    }

    public static final String ISSUE_SRC_RECORD = "RECORD";
    public static final String ISSUE_SRC_TIMEOUT = "TIMEOUT";
    public static final String ISSUE_SRC_CONSECUTIVE = "CONSECUTIVE";
    public static final String ISSUE_SRC_MANUAL = "MANUAL";

    public static final Map<String, String> ISSUE_SOURCES = new LinkedHashMap<>();

    static {
        ISSUE_SOURCES.put(ISSUE_SRC_RECORD, "点检不合格");
        ISSUE_SOURCES.put(ISSUE_SRC_TIMEOUT, "点检超时");
        ISSUE_SOURCES.put(ISSUE_SRC_CONSECUTIVE, "连续不合格");
        ISSUE_SOURCES.put(ISSUE_SRC_MANUAL, "人工上报");
    }

    public static final String LEVEL_LOW = "LOW";
    public static final String LEVEL_MEDIUM = "MEDIUM";
    public static final String LEVEL_HIGH = "HIGH";
    public static final String LEVEL_URGENT = "URGENT";

    public static final Map<String, String> ISSUE_LEVELS = new LinkedHashMap<>();

    static {
        ISSUE_LEVELS.put(LEVEL_LOW, "低");
        ISSUE_LEVELS.put(LEVEL_MEDIUM, "中");
        ISSUE_LEVELS.put(LEVEL_HIGH, "高");
        ISSUE_LEVELS.put(LEVEL_URGENT, "紧急");
    }

    // ---------------------------------------------------------------- 模板状态

    public static final String TPL_DRAFT = "DRAFT";
    public static final String TPL_PUBLISHED = "PUBLISHED";
    public static final String TPL_ARCHIVED = "ARCHIVED";

    public static final Map<String, String> TPL_STATUSES = new LinkedHashMap<>();

    static {
        TPL_STATUSES.put(TPL_DRAFT, "草稿");
        TPL_STATUSES.put(TPL_PUBLISHED, "已发布");
        TPL_STATUSES.put(TPL_ARCHIVED, "已归档");
    }

    // ---------------------------------------------------------------- 扫码分支（/mobile/scan）

    /** 有可执行任务：直接进执行页 */
    public static final String SCAN_TASK = "TASK";
    /** 今日已完成：跳结果页，不重复建单 */
    public static final String SCAN_DONE = "DONE";
    /** 今日无计划任务：客户端按「临时点检」建 MANUAL 任务 */
    public static final String SCAN_NO_TASK = "NO_TASK";

    public static final Map<String, String> SCAN_BRANCHES = new LinkedHashMap<>();

    static {
        SCAN_BRANCHES.put(SCAN_TASK, "有可执行任务");
        SCAN_BRANCHES.put(SCAN_DONE, "今日已完成");
        SCAN_BRANCHES.put(SCAN_NO_TASK, "今日无计划任务");
    }

    /** 模板来源：任务自带的版本（历史任务必须按当时的版本填，不能用今天的最新版） */
    public static final String TPL_SRC_TASK = "TASK";
    /** 模板来源：按计划/历史推断出模板后，取当前生效的最新版本 */
    public static final String TPL_SRC_CURRENT = "CURRENT";

    public static final Map<String, String> TPL_SOURCES = new LinkedHashMap<>();

    static {
        TPL_SOURCES.put(TPL_SRC_TASK, "任务版本");
        TPL_SOURCES.put(TPL_SRC_CURRENT, "当前生效版本");
    }

    // ---------------------------------------------------------------- 错误码（基址 13000）

    /** 模板已发布，不可修改 */
    public static final int ERR_TPL_LOCKED = ModuleCode.INSPECTION.error(1);
    /** 模板无已发布版本 */
    public static final int ERR_TPL_NO_RELEASE = ModuleCode.INSPECTION.error(2);
    /** 计划目标已停用/报废 */
    public static final int ERR_TARGET_INACTIVE = ModuleCode.INSPECTION.error(3);
    /** 任务不存在或无权访问 */
    public static final int ERR_TASK_NOT_FOUND = ModuleCode.INSPECTION.error(4);
    /** 任务已被他人完成 */
    public static final int ERR_TASK_TAKEN = ModuleCode.INSPECTION.error(5);
    /** 任务已作废 */
    public static final int ERR_TASK_VOIDED = ModuleCode.INSPECTION.error(6);
    /** 超出允许补录期限 */
    public static final int ERR_SUPPLEMENT_EXPIRED = ModuleCode.INSPECTION.error(7);
    /** 记录已提交，不可修改 */
    public static final int ERR_RECORD_LOCKED = ModuleCode.INSPECTION.error(8);
    /** 模板版本已归档 */
    public static final int ERR_TPL_VER_ARCHIVED = ModuleCode.INSPECTION.error(9);
    /** 二维码无效或已失效 */
    public static final int ERR_QR_INVALID = ModuleCode.INSPECTION.error(10);
    /** 异常单状态不允许该操作 */
    public static final int ERR_ISSUE_STATE = ModuleCode.INSPECTION.error(11);
    /** 计划重复（同目标同模板同周期同时间窗） */
    public static final int ERR_PLAN_DUPLICATE = ModuleCode.INSPECTION.error(12);
    /** 目标未配置责任人/分组，无法派单 */
    public static final int ERR_NO_ASSIGNEE = ModuleCode.INSPECTION.error(13);
    /** 参数不合法（点检项缺项 / 多传 / 判定字段非法） */
    public static final int ERR_PARAM_INVALID = ModuleCode.INSPECTION.error(14);

    // ---------------------------------------------------------------- 标签与校验

    public static String label(Map<String, String> map, String code) {
        if (code == null) {
            return "";
        }
        return map.getOrDefault(code, code);
    }

    public static String itemTypeLabel(String code) {
        return label(ITEM_TYPES, code);
    }

    public static String judgeTypeLabel(String code) {
        return label(JUDGE_TYPES, code);
    }

    public static String judgeResultLabel(String code) {
        return label(JUDGE_RESULTS, code);
    }

    public static String recordResultLabel(String code) {
        return label(RECORD_RESULTS, code);
    }

    public static String cycleTypeLabel(String code) {
        return label(CYCLE_TYPES, code);
    }

    public static String taskStatusLabel(String code) {
        return label(TASK_STATUSES, code);
    }

    public static String taskSourceLabel(String code) {
        return label(TASK_SOURCES, code);
    }

    public static String taskActionLabel(String code) {
        return label(TASK_ACTIONS, code);
    }

    public static String issueStatusLabel(String code) {
        return label(ISSUE_STATUSES, code);
    }

    public static String issueSourceLabel(String code) {
        return label(ISSUE_SOURCES, code);
    }

    public static String issueActionLabel(String code) {
        return label(ISSUE_ACTIONS, code);
    }

    public static String levelLabel(String code) {
        return label(ISSUE_LEVELS, code);
    }

    public static String tplStatusLabel(String code) {
        return label(TPL_STATUSES, code);
    }

    public static String assigneeTypeLabel(String code) {
        return label(ASSIGNEE_TYPES, code);
    }

    public static String voidReasonLabel(String code) {
        return label(VOID_REASONS, code);
    }

    public static boolean isItemType(String code) {
        return code != null && ITEM_TYPES.containsKey(code);
    }

    public static boolean isJudgeType(String code) {
        return code != null && JUDGE_TYPES.containsKey(code);
    }

    public static boolean isCycleType(String code) {
        return code != null && CYCLE_TYPES.containsKey(code);
    }

    public static boolean isAssigneeType(String code) {
        return code != null && ASSIGNEE_TYPES.containsKey(code);
    }

    public static boolean isIssueLevel(String code) {
        return code != null && ISSUE_LEVELS.containsKey(code);
    }

    public static boolean isTargetType(String code) {
        return code != null && TARGET_TYPES.containsKey(code);
    }

    public static boolean isTaskStatus(String code) {
        return code != null && TASK_STATUSES.containsKey(code);
    }

    public static String scanBranchLabel(String code) {
        return label(SCAN_BRANCHES, code);
    }

    public static String tplSourceLabel(String code) {
        return label(TPL_SOURCES, code);
    }
}

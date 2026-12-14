package com.company.pm.task.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工程任务模块常量。
 *
 * 口径：一条 tsk_task = 一个工程运维任务；一条 tsk_progress = 一次进度上报；
 * 一条 tsk_deliverable = 一份交付物。「逾期」是实时派生状态，不落库。
 */
public final class TskConstants {

    private TskConstants() {
    }

    public static final String MODULE = "task";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_DELIVERABLES = MODULE + ".deliverables";
    public static final String SUB_TASKS = MODULE + ".tasks";

    // ---------------------------------------------------------------- 任务状态

    public static final String STATUS_TODO = "TODO";
    public static final String STATUS_DOING = "DOING";
    public static final String STATUS_DONE = "DONE";
    public static final String STATUS_CANCELLED = "CANCELLED";
    /** 派生状态：plan_end 已过且未完成，不落库 */
    public static final String STATUS_OVERDUE = "OVERDUE";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_TODO, "未开始");
        STATUS_LABELS.put(STATUS_DOING, "进行中");
        STATUS_LABELS.put(STATUS_DONE, "已完成");
        STATUS_LABELS.put(STATUS_OVERDUE, "已逾期");
        STATUS_LABELS.put(STATUS_CANCELLED, "已取消");
    }

    /** 终态：完成 / 取消后不再推进度、不再改交付物 */
    public static boolean isTerminal(String status) {
        return STATUS_DONE.equals(status) || STATUS_CANCELLED.equals(status);
    }

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    // ---------------------------------------------------------------- 任务类型（字典 tsk_type）

    public static final String TYPE_DAILY = "DAILY";
    public static final String TYPE_INSPECT = "INSPECT";
    public static final String TYPE_RECTIFY = "RECTIFY";
    public static final String TYPE_EMERGENCY = "EMERGENCY";
    public static final String TYPE_OVERHAUL = "OVERHAUL";
    public static final String TYPE_OTHER = "OTHER";

    public static final Map<String, String> TASK_TYPES = new LinkedHashMap<>();

    static {
        TASK_TYPES.put(TYPE_DAILY, "日常运维");
        TASK_TYPES.put(TYPE_INSPECT, "巡检排查");
        TASK_TYPES.put(TYPE_RECTIFY, "专项整改");
        TASK_TYPES.put(TYPE_EMERGENCY, "应急抢修");
        TASK_TYPES.put(TYPE_OVERHAUL, "定期大修");
        TASK_TYPES.put(TYPE_OTHER, "其他");
    }

    public static String typeLabel(String code) {
        return TASK_TYPES.getOrDefault(code, code == null ? "" : code);
    }

    public static boolean isType(String code) {
        return code != null && TASK_TYPES.containsKey(code);
    }

    public static String typeOrDefault(String code) {
        return isType(code) ? code : TYPE_OTHER;
    }

    // ---------------------------------------------------------------- 优先级（字典 tsk_priority）

    public static final String PRIORITY_P0 = "P0";
    public static final String PRIORITY_P1 = "P1";
    public static final String PRIORITY_P2 = "P2";
    public static final String PRIORITY_P3 = "P3";

    public static final Map<String, String> PRIORITIES = new LinkedHashMap<>();

    static {
        PRIORITIES.put(PRIORITY_P0, "P0 紧急");
        PRIORITIES.put(PRIORITY_P1, "P1 高");
        PRIORITIES.put(PRIORITY_P2, "P2 中");
        PRIORITIES.put(PRIORITY_P3, "P3 低");
    }

    public static String priorityLabel(String code) {
        return PRIORITIES.getOrDefault(code, code == null ? "" : code);
    }

    public static String priorityOrDefault(String code) {
        return code != null && PRIORITIES.containsKey(code) ? code : PRIORITY_P2;
    }

    // ---------------------------------------------------------------- 交付物

    public static final String DEL_PENDING = "PENDING";
    public static final String DEL_SUBMITTED = "SUBMITTED";
    public static final String DEL_ACCEPTED = "ACCEPTED";
    public static final String DEL_REJECTED = "REJECTED";

    public static final Map<String, String> DELIVERABLE_STATUS_LABELS = new LinkedHashMap<>();

    static {
        DELIVERABLE_STATUS_LABELS.put(DEL_PENDING, "待提交");
        DELIVERABLE_STATUS_LABELS.put(DEL_SUBMITTED, "已提交");
        DELIVERABLE_STATUS_LABELS.put(DEL_ACCEPTED, "已验收");
        DELIVERABLE_STATUS_LABELS.put(DEL_REJECTED, "不合格");
    }

    public static String deliverableStatusLabel(String code) {
        return DELIVERABLE_STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static boolean isDeliverableStatus(String code) {
        return code != null && DELIVERABLE_STATUS_LABELS.containsKey(code);
    }

    public static final String DELIVERABLE_TYPE_REPORT = "REPORT";
    public static final String DELIVERABLE_TYPE_LIST = "LIST";
    public static final String DELIVERABLE_TYPE_PHOTO = "PHOTO";
    public static final String DELIVERABLE_TYPE_DRAWING = "DRAWING";
    public static final String DELIVERABLE_TYPE_DOC = "DOC";
    public static final String DELIVERABLE_TYPE_OTHER = "OTHER";

    public static final Map<String, String> DELIVERABLE_TYPES = new LinkedHashMap<>();

    static {
        DELIVERABLE_TYPES.put(DELIVERABLE_TYPE_REPORT, "报告");
        DELIVERABLE_TYPES.put(DELIVERABLE_TYPE_LIST, "清单");
        DELIVERABLE_TYPES.put(DELIVERABLE_TYPE_PHOTO, "照片");
        DELIVERABLE_TYPES.put(DELIVERABLE_TYPE_DRAWING, "图纸");
        DELIVERABLE_TYPES.put(DELIVERABLE_TYPE_DOC, "文档");
        DELIVERABLE_TYPES.put(DELIVERABLE_TYPE_OTHER, "其他");
    }

    public static String deliverableTypeLabel(String code) {
        return DELIVERABLE_TYPES.getOrDefault(code, code == null ? "" : code);
    }

    public static String deliverableTypeOrDefault(String code) {
        return code != null && DELIVERABLE_TYPES.containsKey(code) ? code : DELIVERABLE_TYPE_OTHER;
    }
}

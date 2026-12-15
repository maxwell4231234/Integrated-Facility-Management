package com.company.pm.equipment.constant;

import com.company.pm.maintenance.constant.MntConstants;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 设备台账常量。
 *
 * <p>「所属系统」直接复用维保模块的 11 个枚举（{@link MntConstants#SYSTEMS}），
 * 不另造一套分类，否则「消防设备 N 台」和「消防维保 N 项」两个口径永远对不上。
 */
public final class EqpConstants {

    private EqpConstants() {
    }

    public static final String MODULE = "equipment";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_ASSETS = MODULE + ".assets";
    public static final String SUB_ATTACHMENTS = MODULE + ".attachments";
    public static final String SUB_CATEGORIES = MODULE + ".categories";
    public static final String SUB_LOCATIONS = MODULE + ".locations";

    // ---------------------------------------------------------------- 生命周期状态

    public static final String STATUS_STOCK = "STOCK";
    public static final String STATUS_IN_USE = "IN_USE";
    public static final String STATUS_REPAIR = "REPAIR";
    public static final String STATUS_IDLE = "IDLE";
    public static final String STATUS_STOPPED = "STOPPED";
    public static final String STATUS_SCRAPPED = "SCRAPPED";

    public static final Map<String, String> STATUSES = new LinkedHashMap<>();

    static {
        STATUSES.put(STATUS_STOCK, "在库");
        STATUSES.put(STATUS_IN_USE, "在用");
        STATUSES.put(STATUS_REPAIR, "维修中");
        STATUSES.put(STATUS_IDLE, "闲置");
        STATUSES.put(STATUS_STOPPED, "停用");
        STATUSES.put(STATUS_SCRAPPED, "报废");
    }

    /** 停用 / 闲置 / 在库：这几类设备不参与维保排程 */
    public static boolean pausesMaintenance(String status) {
        return STATUS_STOCK.equals(status) || STATUS_IDLE.equals(status) || STATUS_STOPPED.equals(status);
    }

    // ---------------------------------------------------------------- 关键等级

    public static final Map<String, String> CRITICALS = new LinkedHashMap<>();

    static {
        CRITICALS.put("A", "A 类（关键）");
        CRITICALS.put("B", "B 类（重要）");
        CRITICALS.put("C", "C 类（一般）");
    }

    // ---------------------------------------------------------------- 位置层级

    public static final Map<String, String> LOC_LEVELS = new LinkedHashMap<>();

    static {
        LOC_LEVELS.put("PARK", "园区");
        LOC_LEVELS.put("BUILDING", "楼栋");
        LOC_LEVELS.put("FLOOR", "楼层");
        LOC_LEVELS.put("ROOM", "机房");
        LOC_LEVELS.put("AREA", "区域");
    }

    // ---------------------------------------------------------------- 异动类型

    public static final Map<String, String> LOG_TYPES = new LinkedHashMap<>();

    /** 点检记录提交后写的履历类型（inspection 模块写；不加进这里设备详情会显示成孤儿码） */
    public static final String LOG_CHECK = "CHECK";

    static {
        LOG_TYPES.put("CREATE", "建档");
        LOG_TYPES.put("UPDATE", "修改");
        LOG_TYPES.put("STATUS", "状态变更");
        LOG_TYPES.put("MOVE", "位置调拨");
        LOG_TYPES.put("REPAIR", "维修");
        LOG_TYPES.put("SCRAP", "报废");
        LOG_TYPES.put(LOG_CHECK, "点检");
    }

    // ---------------------------------------------------------------- 附件类型

    public static final Map<String, String> ATTACH_KINDS = new LinkedHashMap<>();

    static {
        ATTACH_KINDS.put("PLATE", "铭牌照片");
        ATTACH_KINDS.put("CERT", "合格证");
        ATTACH_KINDS.put("MANUAL", "说明书");
        ATTACH_KINDS.put("ACCEPT", "验收单");
        ATTACH_KINDS.put("OTHER", "其他资料");
    }

    // ---------------------------------------------------------------- 编号

    /** 系统 → 编号里的缩写段。3-4 位，保证编号长度可控 */
    private static final Map<String, String> SYS_ABBR = new LinkedHashMap<>();

    static {
        SYS_ABBR.put("HVAC", "HVAC");
        SYS_ABBR.put("PLUMBING", "PLUM");
        SYS_ABBR.put("ELECTRIC", "ELEC");
        SYS_ABBR.put("FIRE", "FIRE");
        SYS_ABBR.put("ELEVATOR", "ELEV");
        SYS_ABBR.put("WEAK_CURRENT", "WEAK");
        SYS_ABBR.put("BUILDING", "BLDG");
        SYS_ABBR.put("GAS", "GAS");
        SYS_ABBR.put("KITCHEN", "KTCH");
        SYS_ABBR.put("SPECIAL", "SPEC");
        SYS_ABBR.put("OTHER", "OTH");
    }

    // ---------------------------------------------------------------- 工具方法

    public static String statusLabel(String code) {
        return STATUSES.getOrDefault(code, code == null ? "" : code);
    }

    public static String criticalLabel(String code) {
        return CRITICALS.getOrDefault(code, code == null ? "" : code);
    }

    public static String levelLabel(String code) {
        return LOC_LEVELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String logTypeLabel(String code) {
        return LOG_TYPES.getOrDefault(code, code == null ? "" : code);
    }

    public static String attachKindLabel(String code) {
        return ATTACH_KINDS.getOrDefault(code, code == null ? "" : code);
    }

    public static String sysLabel(String code) {
        return MntConstants.sysLabel(code);
    }

    public static String cycleLabel(String code) {
        return MntConstants.cycleLabel(code);
    }

    public static String modeLabel(String code) {
        return MntConstants.modeLabel(code);
    }

    public static String abbr(String system) {
        return SYS_ABBR.getOrDefault(system, "EQP");
    }

    public static boolean isStatus(String code) {
        return code != null && STATUSES.containsKey(code);
    }

    public static boolean isLogType(String code) {
        return code != null && LOG_TYPES.containsKey(code);
    }

    public static boolean isAttachKind(String code) {
        return code != null && ATTACH_KINDS.containsKey(code);
    }

    public static boolean isCritical(String code) {
        return code != null && CRITICALS.containsKey(code);
    }

    public static boolean isLevel(String code) {
        return code != null && LOC_LEVELS.containsKey(code);
    }
}

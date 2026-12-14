package com.company.pm.inventory.constant;

/**
 * 仓库管理模块常量：模块编码、状态、业务类型、字典键。
 */
public final class InvConstants {

    /** 模块编码，与 ModuleCode.INVENTORY 一致 */
    public static final String MODULE = "inventory";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_CATEGORIES = MODULE + ".categories";
    public static final String SUB_CHECKS = MODULE + ".checks";
    public static final String SUB_LOCATIONS = MODULE + ".locations";
    public static final String SUB_MATERIALS = MODULE + ".materials";
    public static final String SUB_ORDERS = MODULE + ".orders";
    public static final String SUB_STOCKS = MODULE + ".stocks";
    public static final String SUB_SUPPLIERS = MODULE + ".suppliers";
    public static final String SUB_WAREHOUSES = MODULE + ".warehouses";

    // ---- 单据类型 ----
    public static final String TYPE_IN = "IN";
    public static final String TYPE_OUT = "OUT";

    // ---- 单据状态 ----
    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_DONE = "DONE";
    public static final String STATUS_VOID = "VOID";

    // ---- 出/入库业务类型 ----
    public static final String BIZ_PURCHASE = "PURCHASE"; // 采购入库
    public static final String BIZ_RETURN = "RETURN";     // 退料入库
    public static final String BIZ_GAIN = "GAIN";         // 盘盈入库
    public static final String BIZ_OTHER_IN = "OTHER_IN"; // 其他入库
    public static final String BIZ_PICK = "PICK";         // 领用出库
    public static final String BIZ_BORROW = "BORROW";     // 借用出库（与领用不区分，仅标签）
    public static final String BIZ_SCRAP = "SCRAP";       // 报损出库
    public static final String BIZ_LOSS = "LOSS";         // 盘亏出库
    public static final String BIZ_OTHER_OUT = "OTHER_OUT"; // 其他出库

    // ---- 流水方向 ----
    public static final String DIR_IN = "IN";
    public static final String DIR_OUT = "OUT";

    // ---- 物料类别 ----
    public static final String KIND_PART = "PART";             // 备件
    public static final String KIND_MATERIAL = "MATERIAL";     // 物料
    public static final String KIND_TOOL = "TOOL";             // 工具
    public static final String KIND_CONSUMABLE = "CONSUMABLE"; // 耗材

    // ---- 盘点 ----
    public static final String SCOPE_ALL = "ALL";
    public static final String SCOPE_PARTIAL = "PARTIAL";

    private InvConstants() {
    }

    /** 状态中文名 */
    public static String statusLabel(String status) {
        if (status == null) {
            return "-";
        }
        return switch (status) {
            case STATUS_DRAFT -> "草稿";
            case STATUS_DONE -> "已过账";
            case STATUS_VOID -> "已作废";
            default -> status;
        };
    }

    /** 物料类别中文名 */
    public static String kindLabel(String kind) {
        if (kind == null) {
            return "-";
        }
        return switch (kind) {
            case KIND_PART -> "备件";
            case KIND_MATERIAL -> "物料";
            case KIND_TOOL -> "工具";
            case KIND_CONSUMABLE -> "耗材";
            default -> kind;
        };
    }

    /** 业务类型中文名 */
    public static String bizTypeLabel(String bizType) {
        if (bizType == null) {
            return "-";
        }
        return switch (bizType) {
            case BIZ_PURCHASE -> "采购入库";
            case BIZ_RETURN -> "退料入库";
            case BIZ_GAIN -> "盘盈入库";
            case BIZ_OTHER_IN -> "其他入库";
            case BIZ_PICK -> "领用出库";
            case BIZ_BORROW -> "借用出库";
            case BIZ_SCRAP -> "报损出库";
            case BIZ_LOSS -> "盘亏出库";
            case BIZ_OTHER_OUT -> "其他出库";
            default -> bizType;
        };
    }

    /** 判断是否为入库业务类型 */
    public static boolean isIn(String bizType) {
        return BIZ_PURCHASE.equals(bizType) || BIZ_RETURN.equals(bizType)
                || BIZ_GAIN.equals(bizType) || BIZ_OTHER_IN.equals(bizType);
    }

    /** 判断是否为出库业务类型 */
    public static boolean isOut(String bizType) {
        return BIZ_PICK.equals(bizType) || BIZ_BORROW.equals(bizType)
                || BIZ_SCRAP.equals(bizType) || BIZ_LOSS.equals(bizType)
                || BIZ_OTHER_OUT.equals(bizType);
    }
}

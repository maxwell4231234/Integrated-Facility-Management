package com.company.pm.supplier.constant;

import com.company.pm.common.base.ModuleCode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 供应商管理模块常量：模块编码、准入状态机、供应商类型、资质类型、评级权重。
 *
 * 口径：一条 sup_supplier = 一个外部主体；状态只表达准入资格，不表达合作状态。
 * 状态迁移走白名单校验，非法迁移直接抛 12003。
 */
public final class SupConstants {

    private SupConstants() {
    }

    /** 模块编码，与 ModuleCode.SUPPLIER 一致 */
    public static final String MODULE = "supplier";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_ALERTS = MODULE + ".alerts";
    public static final String SUB_CONTACTS = MODULE + ".contacts";
    public static final String SUB_EVALUATIONS = MODULE + ".evaluations";
    public static final String SUB_QUALIFICATIONS = MODULE + ".qualifications";
    public static final String SUB_SUPPLIERS = MODULE + ".suppliers";

    // ---------------------------------------------------------------- 准入状态

    /** 待准入：新建默认态，不能被合同引用 */
    public static final String STATUS_PENDING = "PENDING";
    /** 合格：可签合同 */
    public static final String STATUS_QUALIFIED = "QUALIFIED";
    /** 暂停：不可签新合同，已有合同继续履约 */
    public static final String STATUS_SUSPENDED = "SUSPENDED";
    /** 黑名单：不可签新合同，需高亮提示 */
    public static final String STATUS_BLACKLIST = "BLACKLIST";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(STATUS_PENDING, "待准入");
        STATUS_LABELS.put(STATUS_QUALIFIED, "合格");
        STATUS_LABELS.put(STATUS_SUSPENDED, "暂停");
        STATUS_LABELS.put(STATUS_BLACKLIST, "黑名单");
    }

    /** 合法状态迁移白名单：from -> 允许的 to 集合 */
    public static final Map<String, Set<String>> TRANSITIONS = Map.of(
            STATUS_PENDING, Set.of(STATUS_QUALIFIED),
            STATUS_QUALIFIED, Set.of(STATUS_SUSPENDED, STATUS_BLACKLIST),
            STATUS_SUSPENDED, Set.of(STATUS_QUALIFIED, STATUS_BLACKLIST),
            STATUS_BLACKLIST, Set.of(STATUS_SUSPENDED)
    );

    // ---------------------------------------------------------------- 供应商类型

    public static final String TYPE_SERVICE = "SERVICE";
    public static final String TYPE_ENGINEERING = "ENGINEERING";
    public static final String TYPE_MATERIAL = "MATERIAL";
    public static final String TYPE_LEASE = "LEASE";
    public static final String TYPE_OTHER = "OTHER";

    public static final Map<String, String> TYPES = new LinkedHashMap<>();

    static {
        TYPES.put(TYPE_SERVICE, "服务类");
        TYPES.put(TYPE_ENGINEERING, "工程类");
        TYPES.put(TYPE_MATERIAL, "物资类");
        TYPES.put(TYPE_LEASE, "租赁类");
        TYPES.put(TYPE_OTHER, "其他");
    }

    // ---------------------------------------------------------------- 资质类型

    public static final String QUAL_BUSINESS_LICENSE = "BUSINESS_LICENSE";
    public static final String QUAL_QUAL_CERT = "QUAL_CERT";
    public static final String QUAL_SAFETY_CERT = "SAFETY_CERT";
    public static final String QUAL_ISO = "ISO";
    public static final String QUAL_OTHER = "OTHER";

    public static final Map<String, String> QUAL_TYPES = new LinkedHashMap<>();

    static {
        QUAL_TYPES.put(QUAL_BUSINESS_LICENSE, "营业执照");
        QUAL_TYPES.put(QUAL_QUAL_CERT, "资质证书");
        QUAL_TYPES.put(QUAL_SAFETY_CERT, "安全生产许可证");
        QUAL_TYPES.put(QUAL_ISO, "体系认证");
        QUAL_TYPES.put(QUAL_OTHER, "其他");
    }

    // ---------------------------------------------------------------- 评级

    /** 四项权重：质量 40% / 交付 30% / 服务 20% / 价格 10% */
    public static final BigDecimal W_QUALITY = new BigDecimal("0.4");
    public static final BigDecimal W_DELIVERY = new BigDecimal("0.3");
    public static final BigDecimal W_SERVICE = new BigDecimal("0.2");
    public static final BigDecimal W_PRICE = new BigDecimal("0.1");

    /** 等级阈值：>=90 A，>=80 B，>=70 C，其余 D */
    public static final BigDecimal GRADE_A = new BigDecimal("90");
    public static final BigDecimal GRADE_B = new BigDecimal("80");
    public static final BigDecimal GRADE_C = new BigDecimal("70");

    /** 资质到期预警天数（只提醒，不自动改状态） */
    public static final int QUAL_EXPIRE_WARN_DAYS = 30;

    /** 暂停超过多少天建议清理 */
    public static final int SUSPEND_CLEAN_DAYS = 180;

    // ---------------------------------------------------------------- 错误码

    public static final int ERR_CODE_DUP = ModuleCode.SUPPLIER.error(1);
    public static final int ERR_CREDIT_DUP = ModuleCode.SUPPLIER.error(2);
    public static final int ERR_BAD_TRANSITION = ModuleCode.SUPPLIER.error(3);
    public static final int ERR_HAS_ACTIVE_CONTRACT = ModuleCode.SUPPLIER.error(4);
    public static final int ERR_NO_LICENSE = ModuleCode.SUPPLIER.error(5);
    public static final int ERR_EVAL_DUP = ModuleCode.SUPPLIER.error(6);
    public static final int ERR_CONTACT_DUP = ModuleCode.SUPPLIER.error(7);
    public static final int ERR_PRIMARY_EXISTS = ModuleCode.SUPPLIER.error(8);
    public static final int ERR_FILE_SAVE = ModuleCode.SUPPLIER.error(9);
    public static final int ERR_TEMPLATE_VERSION = ModuleCode.SUPPLIER.error(10);
    /** 资质重复：同供应商下「类型 + 证书编号」重复，或重复的营业执照 */
    public static final int ERR_QUAL_DUP = ModuleCode.SUPPLIER.error(11);

    // ---------------------------------------------------------------- 工具方法

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    public static String typeLabel(String code) {
        return TYPES.getOrDefault(code, code == null ? "" : code);
    }

    public static String qualTypeLabel(String code) {
        return QUAL_TYPES.getOrDefault(code, code == null ? "" : code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    public static boolean isType(String code) {
        return code != null && TYPES.containsKey(code);
    }

    public static boolean isQualType(String code) {
        return code != null && QUAL_TYPES.containsKey(code);
    }

    /** 迁移是否合法 */
    public static boolean canTransit(String from, String to) {
        if (from == null || to == null || from.equals(to)) {
            return false;
        }
        Set<String> allowed = TRANSITIONS.get(from);
        return allowed != null && allowed.contains(to);
    }

    /** 是否可用于新合同（只有合格态可以） */
    public static boolean canSignContract(String status) {
        return STATUS_QUALIFIED.equals(status);
    }

    /** 总分：加权求和，保留 2 位 */
    public static BigDecimal totalScore(BigDecimal q, BigDecimal d, BigDecimal s, BigDecimal p) {
        BigDecimal total = BigDecimal.ZERO;
        if (q != null) {
            total = total.add(q.multiply(W_QUALITY));
        }
        if (d != null) {
            total = total.add(d.multiply(W_DELIVERY));
        }
        if (s != null) {
            total = total.add(s.multiply(W_SERVICE));
        }
        if (p != null) {
            total = total.add(p.multiply(W_PRICE));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /** 等级：A/B/C/D */
    public static String grade(BigDecimal total) {
        if (total == null) {
            return null;
        }
        if (total.compareTo(GRADE_A) >= 0) {
            return "A";
        }
        if (total.compareTo(GRADE_B) >= 0) {
            return "B";
        }
        if (total.compareTo(GRADE_C) >= 0) {
            return "C";
        }
        return "D";
    }
}

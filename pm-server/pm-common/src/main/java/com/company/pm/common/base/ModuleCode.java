package com.company.pm.common.base;

/**
 * 六大业务模块登记表。新增模块时在此登记：模块编码（= 接口前缀去掉 /api/）、表前缀、错误码基址、中文名。
 * 权限、字典、审计、归档、错误码全部以 moduleCode 为维度，避免模块之间硬编码字符串。
 */
public enum ModuleCode {

    MAINTENANCE("maintenance", "mnt_", 2000, "维保管理"),
    TRAINING("training", "trn_", 3000, "培训管理"),
    CONTRACT("contract", "ctr_", 4000, "合同管理"),
    PROJECT("project", "prj_", 5000, "工程施工"),
    SCHEDULE("schedule", "sch_", 6000, "排班管理"),
    DOC("doc", "doc_", 7000, "文件管理"),
    EQUIPMENT("equipment", "eqp_", 9000, "设备台账"),
    INVENTORY("inventory", "inv_", 10000, "仓库管理"),
    TASK("task", "tsk_", 11000, "工程任务管理"),
    SUPPLIER("supplier", "sup_", 12000, "供应商管理"),
    INSPECTION("inspection", "ins_", 13000, "点检管理"),
    ENERGY("energy", "enm_", 14000, "能源管理"),
    SYSTEM("system", "sys_", 8000, "系统管理");

    private final String code;
    private final String tablePrefix;
    private final int errorBase;
    private final String label;

    ModuleCode(String code, String tablePrefix, int errorBase, String label) {
        this.code = code;
        this.tablePrefix = tablePrefix;
        this.errorBase = errorBase;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getTablePrefix() {
        return tablePrefix;
    }

    public int getErrorBase() {
        return errorBase;
    }

    public String getLabel() {
        return label;
    }

    /** 模块内第 n 个错误码（n 从 1 开始） */
    public int error(int n) {
        return errorBase + n;
    }

    public static ModuleCode of(String code) {
        for (ModuleCode m : values()) {
            if (m.code.equalsIgnoreCase(code)) {
                return m;
            }
        }
        throw new IllegalArgumentException("未知模块：" + code);
    }
}

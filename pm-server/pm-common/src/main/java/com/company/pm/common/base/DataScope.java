package com.company.pm.common.base;

/**
 * 数据范围。挂在角色上，决定这个角色能看到「谁录的数据」。
 *
 * <p>只作用于业务单据表（见 {@code DataScopeHandler} 白名单），系统表、字典表、
 * 被别的模块当选项源用的台账表一律不拦——否则 A 模块的列表会把 B 模块的引用打断。
 *
 * <p>默认 {@link #ALL}，升级后行为与升级前完全一致；要收紧由管理员在角色页面显式改。
 */
public enum DataScope {

    /** 全部数据（默认，兼容历史） */
    ALL("全部数据"),
    /** 本部门及下级部门的人录的数据 */
    DEPT("本部门及下级"),
    /** 只有自己录的数据 */
    SELF("仅本人");

    private final String label;

    DataScope(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static DataScope of(String code) {
        if (code == null || code.isBlank()) {
            return ALL;
        }
        for (DataScope s : values()) {
            if (s.name().equalsIgnoreCase(code.trim())) {
                return s;
            }
        }
        return ALL;
    }

    /** 一个人挂多个角色时取最宽的那个，避免「多给一个角色反而看得更少」 */
    public static DataScope widest(DataScope a, DataScope b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.ordinal() <= b.ordinal() ? a : b;
    }
}

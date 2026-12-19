package com.company.pm.common.base;

import com.company.pm.common.exception.BizException;

/**
 * 写行数守卫：MyBatis-Plus 的 {@code @Version} 乐观锁在冲突时只会让 update 返回 0 行，
 * 不会抛异常。不检查就会「接口返回成功、数据库没改」。统一在这里转成 1009。
 */
public final class RowGuard {

    public static final String DEFAULT_MSG = "数据已被他人修改，请刷新后重试";

    private RowGuard() {
    }

    public static void updated(int rows) {
        updated(rows, DEFAULT_MSG);
    }

    public static void updated(int rows, String message) {
        if (rows <= 0) {
            throw BizException.conflict(message);
        }
    }

    public static void deleted(int rows, String message) {
        if (rows <= 0) {
            throw BizException.conflict(message);
        }
    }
}

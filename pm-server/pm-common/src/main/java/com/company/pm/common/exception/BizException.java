package com.company.pm.common.exception;

import com.company.pm.common.api.ErrorCode;

import java.util.HashMap;
import java.util.Map;

/**
 * 业务异常。可携带额外数据（例如管理密码锁定的 lockUntil）。
 */
public class BizException extends RuntimeException {

    private final int code;
    private final Map<String, Object> extra = new HashMap<>();

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public BizException(String message) {
        this(ErrorCode.INTERNAL_ERROR, message);
    }

    public static BizException param(String message) {
        return new BizException(ErrorCode.PARAM_INVALID, message);
    }

    public static BizException notFound(String message) {
        return new BizException(ErrorCode.NOT_FOUND, message);
    }

    public static BizException conflict(String message) {
        return new BizException(ErrorCode.CONFLICT, message);
    }

    public static BizException forbidden(String message) {
        return new BizException(ErrorCode.FORBIDDEN, message);
    }

    public int getCode() {
        return code;
    }

    public Map<String, Object> getExtra() {
        return extra;
    }

    public BizException with(String key, Object value) {
        this.extra.put(key, value);
        return this;
    }
}

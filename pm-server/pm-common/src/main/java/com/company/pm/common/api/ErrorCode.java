package com.company.pm.common.api;

/**
 * 错误码约定：
 * 1xxx 通用（参数、未登录、无权限、管理密码）
 * 2xxx 维保  3xxx 培训  4xxx 合同  5xxx 工程  6xxx 排班  7xxx 文件  8xxx 系统
 * 各业务模块在自己的 ErrorCode 中以「模块基址 + 序号」定义，避免全局冲突。
 */
public final class ErrorCode {

    public static final int OK = 0;

    /** 参数校验失败 */
    public static final int PARAM_INVALID = 1001;
    /** 需要管理密码验证 */
    public static final int MANAGE_PWD_REQUIRED = 1002;
    /** 管理密码错误 */
    public static final int MANAGE_PWD_WRONG = 1003;
    /** 管理密码锁定 */
    public static final int MANAGE_PWD_LOCKED = 1004;
    /** 未登录 / 登录失效 */
    public static final int UNAUTHORIZED = 1005;
    /** 无权限 */
    public static final int FORBIDDEN = 1006;
    /** 系统维护中 */
    public static final int MAINTENANCE_MODE = 1007;
    /** 数据不存在 */
    public static final int NOT_FOUND = 1008;
    /** 数据冲突（唯一键等） */
    public static final int CONFLICT = 1009;
    /** 服务器内部错误 */
    public static final int INTERNAL_ERROR = 1999;

    private ErrorCode() {
    }
}

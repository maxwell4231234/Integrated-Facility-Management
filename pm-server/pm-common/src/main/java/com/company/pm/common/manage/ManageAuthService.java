package com.company.pm.common.manage;

import com.company.pm.common.security.LoginUser;

import java.time.LocalDateTime;

/**
 * 全局管理密码（与登录密码分离）校验服务，实现位于 system 模块。
 * 管理态按「登录会话（token）」隔离：同一账号在不同终端的登录互不影响。
 */
public interface ManageAuthService {

    /** 当前会话是否已通过管理密码验证 */
    boolean isVerified(LoginUser user);

    /** 会话到期时间，未验证返回 null */
    LocalDateTime expireAt(LoginUser user);

    /** 验证密码；成功写入会话缓存并返回到期时间，失败抛 BizException(1003/1004) */
    LocalDateTime verify(LoginUser user, String password);

    /** 主动退出管理态 */
    void clear(LoginUser user);
}

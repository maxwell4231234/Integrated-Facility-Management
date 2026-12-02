package com.company.pm.common.security;

import java.util.Collections;
import java.util.Set;

/**
 * 登录态用户（由 JWT 解析得到，随请求线程传递）。
 * perms 形如 "maintenance:view" / "maintenance:manage" / "system:audit"。
 */
public class LoginUser {

    private Long id;
    private String username;
    private String realName;
    private Set<String> roles = Collections.emptySet();
    private Set<String> perms = Collections.emptySet();
    /** 本次登录的令牌，用于区分同一账号的不同会话（如管理密码管理态按会话隔离） */
    private String token;

    public LoginUser() {
    }

    public LoginUser(Long id, String username, String realName, Set<String> roles, Set<String> perms) {
        this.id = id;
        this.username = username;
        this.realName = realName;
        this.roles = roles == null ? Collections.emptySet() : roles;
        this.perms = perms == null ? Collections.emptySet() : perms;
    }

    public boolean hasPerm(String module, String action) {
        if (perms == null) {
            return false;
        }
        return perms.contains("*:*") || perms.contains(module + ":" + action);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public Set<String> getRoles() {
        return roles;
    }

    public void setRoles(Set<String> roles) {
        this.roles = roles;
    }

    public Set<String> getPerms() {
        return perms;
    }

    public void setPerms(Set<String> perms) {
        this.perms = perms;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }
}

package com.company.pm.common.security;

import com.company.pm.common.base.DataScope;
import com.company.pm.common.base.PermissionAction;

import java.util.Collections;
import java.util.Set;

/**
 * 登录态用户（由 JWT 解析得到，随请求线程传递）。
 * perms 形如 "maintenance:view" / "maintenance:write" / "maintenance:manage" / "system:audit"。
 */
public class LoginUser {

    private Long id;
    private String username;
    private String realName;
    private Set<String> roles = Collections.emptySet();
    private Set<String> perms = Collections.emptySet();
    /** 本次登录的令牌，用于区分同一账号的不同会话（如管理密码管理态按会话隔离） */
    private String token;

    /** 所属部门；未分配为 null */
    private Long deptId;
    /**
     * 数据范围为 DEPT 时要放的部门 id 集合（含本部门与全部下级）。
     * 登录时一次性展开并写进 JWT，避免每次查询都递归查部门树。
     */
    private Set<Long> deptScope = Collections.emptySet();
    /** 数据范围，默认全部 */
    private DataScope dataScope = DataScope.ALL;

    public LoginUser() {
    }

    public LoginUser(Long id, String username, String realName, Set<String> roles, Set<String> perms) {
        this.id = id;
        this.username = username;
        this.realName = realName;
        this.roles = roles == null ? Collections.emptySet() : roles;
        this.perms = perms == null ? Collections.emptySet() : perms;
    }

    /**
     * 权限判定。命中任一即通过：
     * <pre>
     *   *:*                      超级管理员
     *   module:*                 模块全权
     *   module:action            精确授权
     *   module:manage            蕴含 module:write 与 module:delete（历史兼容）
     * </pre>
     * 判定规则见 {@link com.company.pm.common.base.PermissionAction}。
     */
    public boolean hasPerm(String module, String action) {
        if (perms == null || module == null || action == null) {
            return false;
        }
        if (perms.contains("*:*") || perms.contains(module + ":*")) {
            return true;
        }
        if (perms.contains(module + ":" + action)) {
            return true;
        }
        // manage 是 write + delete 的并集：老数据只有 manage 的，照样能写能删
        if (PermissionAction.MANAGE.equals(action)) {
            return false;
        }
        return perms.contains(module + ":" + PermissionAction.MANAGE)
                && PermissionAction.impliedBy(PermissionAction.MANAGE, action);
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

    public Long getDeptId() {
        return deptId;
    }

    public void setDeptId(Long deptId) {
        this.deptId = deptId;
    }

    public Set<Long> getDeptScope() {
        return deptScope;
    }

    public void setDeptScope(Set<Long> deptScope) {
        this.deptScope = deptScope == null ? Collections.emptySet() : deptScope;
    }

    public DataScope getDataScope() {
        return dataScope == null ? DataScope.ALL : dataScope;
    }

    public void setDataScope(DataScope dataScope) {
        this.dataScope = dataScope == null ? DataScope.ALL : dataScope;
    }

    /** 是否受数据范围限制（管理员与 ALL 不受限，拦截器据此直接放行） */
    public boolean limitedData() {
        return getDataScope() != DataScope.ALL && !perms.contains("*:*");
    }
}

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
     * 权限判定。`code` 可以是模块码（{@code maintenance}）也可以是子模块码
     * （{@code maintenance.reports}）。命中任一即通过：
     * <pre>
     *   *:*                            超级管理员
     *   code:*                         该码全权（code 为子模块时只放行该子模块）
     *   code:action                    精确授权
     *   code:manage                    蕴含 code:write / code:delete（历史兼容）
     *   &lt;module&gt;:*  / &lt;module&gt;:action    父级授权覆盖子模块（线上老数据就是这个形态）
     *   &lt;module&gt;.&lt;sub&gt;:action          反向聚合：请求模块级能力时，任一子模块有就算有
     * </pre>
     *
     * <p>{@code maintenance.reports:view} 这种请求，只要持有 {@code maintenance:view}
     * 或 {@code maintenance:*} 也能通过 —— 所以把注解从模块码换成子模块码，
     * **不需要迁移任何线上权限数据**（见 {@link PermissionCode}）。
     *
     * <p>请求 {@code manage} 动作时不做蕴含回退：否则「给了 write」等于「给了 manage」，
     * 权限会层层放大。
     *
     * @param code   模块码或子模块全码
     * @param action 见 {@link com.company.pm.common.base.PermissionAction}
     */
    public boolean hasPerm(String code, String action) {
        if (perms == null || code == null || action == null) {
            return false;
        }
        if (perms.contains("*:*")) {
            return true;
        }
        String module = PermissionCode.moduleOf(code);
        // 1) 子模块级（细粒度授权优先）
        if (PermissionCode.isSub(code) && granted(code, action)) {
            return true;
        }
        // 2) 模块级：父级授权覆盖子模块，同时兼容线上的老授权记录
        if (granted(module, action)) {
            return true;
        }
        // 3) 反向聚合：请求的是**模块级**能力（概览/看板、表单下拉、敏感字段掩码）时，
        //    该模块下任一子模块授了同一动作也算通过。
        //    为什么必须有：掩码判定（Mask）手里只有模块码，而界面上按子模块勾选；
        //    不聚合的话「勾了合同台账的金额」在掩码那里读不到，金额会白变 ***。
        return !PermissionCode.isSub(code) && anySubGrants(module, action);
    }

    /** 该模块下是否有任一子模块授予了某动作 */
    private boolean anySubGrants(String module, String action) {
        PermissionCatalog.Module m = PermissionCatalog.module(module);
        if (m == null) {
            return false;
        }
        for (PermissionCatalog.Sub s : m.subs()) {
            if (granted(s.fullCode(module), action)) {
                return true;
            }
        }
        return false;
    }

    /** 在某个权限码上判定单条授权是否成立 */
    private boolean granted(String code, String action) {
        if (perms.contains(code + ":*")) {
            return true;
        }
        if (perms.contains(code + ":" + action)) {
            return true;
        }
        if (PermissionAction.MANAGE.equals(action)) {
            return false;
        }
        return perms.contains(code + ":" + PermissionAction.MANAGE)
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

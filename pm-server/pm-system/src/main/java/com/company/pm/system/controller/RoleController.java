package com.company.pm.system.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.system.constant.SysConstants;
import com.company.pm.system.dto.PermModuleVo;
import com.company.pm.system.dto.RolePermSaveRequest;
import com.company.pm.system.dto.RolePermVo;
import com.company.pm.system.dto.RoleVo;
import com.company.pm.system.service.RolePermService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 角色与权限配置。挂在 system:user 动作下——「用户与权限」本来就是一回事。
 * 改权限是高危动作，统一要求管理密码；ADMIN 角色的权限固定为 *:*，接口层也会拒绝修改。
 */
@RestController
@RequestMapping("/api/system/roles")
public class RoleController {

    private final RolePermService rolePermService;

    public RoleController(RolePermService rolePermService) {
        this.rolePermService = rolePermService;
    }

    /** 权限矩阵的列定义：模块 × 可用动作 */
    @GetMapping("/meta")
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    public R<List<PermModuleVo>> meta() {
        return R.ok(rolePermService.moduleMeta());
    }

    /** 数据范围下拉选项：全部数据 / 本部门及下级 / 仅本人 */
    @GetMapping("/data-scopes")
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    public R<List<Map<String, String>>> dataScopes() {
        return R.ok(rolePermService.dataScopeOptions());
    }

    @GetMapping
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    public R<List<RoleVo>> list() {
        return R.ok(rolePermService.listRoles());
    }

    @GetMapping("/{id}/perms")
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    public R<RolePermVo> perms(@PathVariable Long id) {
        return R.ok(rolePermService.permsOf(id));
    }

    @PutMapping("/{id}/perms")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    @AuditLog(module = "system", action = "role_perm_update", target = "role")
    public R<Void> savePerms(@PathVariable Long id, @Valid @RequestBody RolePermSaveRequest req) {
        rolePermService.savePerms(id, req.getPerms(), req.getDataScope());
        return R.ok();
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    @AuditLog(module = "system", action = "role_create", target = "role")
    public R<Long> create(@RequestBody Map<String, String> body) {
        return R.ok(rolePermService.createRole(body.get("code"), body.get("name"), body.get("remark")));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    @AuditLog(module = "system", action = "role_update", target = "role")
    public R<Void> update(@PathVariable Long id, @RequestBody Map<String, String> body) {
        rolePermService.updateRole(id, body.get("name"), body.get("remark"));
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_ROLES, action = "user")
    @AuditLog(module = "system", action = "role_delete", target = "role")
    public R<Void> delete(@PathVariable Long id) {
        rolePermService.deleteRole(id);
        return R.ok();
    }
}

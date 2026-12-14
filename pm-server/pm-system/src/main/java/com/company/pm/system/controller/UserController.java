package com.company.pm.system.controller;

import com.company.pm.common.annotation.PublicApi;
import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.system.constant.SysConstants;
import com.company.pm.system.dto.UserSaveRequest;
import com.company.pm.system.dto.UserVo;
import com.company.pm.system.entity.SysRole;
import com.company.pm.system.service.AuthService;
import com.company.pm.system.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/system/users")
public class UserController {

    private final UserService userService;
    private final AuthService authService;

    public UserController(UserService userService, AuthService authService) {
        this.userService = userService;
        this.authService = authService;
    }

    @GetMapping
    @RequirePermission(module = SysConstants.SUB_USERS, action = "user")
    public R<PageResult<UserVo>> page(@RequestParam(required = false) String keyword,
                                     @RequestParam(required = false) Integer status,
                                     @RequestParam(defaultValue = "1") long page,
                                     @RequestParam(defaultValue = "20") long size) {
        return R.ok(userService.page(keyword, status, page, size));
    }

    /** 责任人下拉（各业务模块共用） */
    @GetMapping("/options")
    @PublicApi(reason = "选人下拉：只返回账号 id 与姓名，业务表单（指派/责任人）需要")
    public R<List<Map<String, Object>>> options() {
        return R.ok(userService.options());
    }

    @GetMapping("/roles")
    @PublicApi(reason = "角色下拉：只返回角色 id/编码/名称，用户管理表单需要，不含权限明细")
    public R<List<SysRole>> roles() {
        return R.ok(authService.allRoles());
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_USERS, action = "user")
    @AuditLog(module = "system", action = "create", target = "user")
    public R<Long> create(@Valid @RequestBody UserSaveRequest req) {
        req.setId(null);
        return R.ok(userService.save(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_USERS, action = "user")
    @AuditLog(module = "system", action = "update", target = "user")
    public R<Long> update(@PathVariable Long id, @Valid @RequestBody UserSaveRequest req) {
        req.setId(id);
        return R.ok(userService.save(req));
    }

    @PutMapping("/{id}/password")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_USERS, action = "user")
    @AuditLog(module = "system", action = "reset_password", target = "user")
    public R<Void> resetPassword(@PathVariable Long id, @RequestBody Map<String, String> body) {
        userService.resetPassword(id, body.get("password"));
        return R.ok();
    }

    @PutMapping("/{id}/status")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_USERS, action = "user")
    @AuditLog(module = "system", action = "toggle_status", target = "user")
    public R<Void> toggleStatus(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        userService.toggleStatus(id, body.get("status"));
        return R.ok();
    }
}

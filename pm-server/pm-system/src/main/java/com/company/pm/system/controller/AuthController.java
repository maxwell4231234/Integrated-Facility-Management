package com.company.pm.system.controller;

import com.company.pm.common.annotation.PublicApi;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.system.dto.LoginRequest;
import com.company.pm.system.dto.LoginResponse;
import com.company.pm.system.entity.SysUser;
import com.company.pm.system.service.AuthService;
import com.company.pm.system.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@PublicApi(reason = "认证入口：登录/当前用户/登出，权限由登录状态本身保证（未登录时本就调不通）")
@RestController
@RequestMapping("/api/system/auth")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;

    public AuthController(AuthService authService, UserService userService) {
        this.authService = authService;
        this.userService = userService;
    }

    @PostMapping("/login")
    public R<LoginResponse> login(@Valid @RequestBody LoginRequest req) {
        return R.ok(authService.login(req));
    }

    @GetMapping("/me")
    public R<LoginResponse> me() {
        LoginUser lu = UserContext.require();
        SysUser user = userService.getById(lu.getId());
        if (user == null) {
            throw new BizException(1005, "用户不存在或已删除");
        }
        return R.ok(authService.profile(user));
    }

    @PostMapping("/logout")
    public R<Map<String, Object>> logout() {
        // 无状态 JWT：客户端丢弃 token 即可；管理态会话一并清除
        return R.ok(Map.of("ok", true));
    }
}

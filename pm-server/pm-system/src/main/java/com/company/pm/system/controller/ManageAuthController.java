package com.company.pm.system.controller;

import com.company.pm.common.annotation.PublicApi;
import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.api.R;
import com.company.pm.common.manage.ManageAuthService;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@PublicApi(reason = "管理密码二次校验入口：它本身就是「提权前的校验」，不能再要求业务权限")
@RestController
@RequestMapping("/api/system/manage-auth")
public class ManageAuthController {

    private final ManageAuthService manageAuthService;

    public ManageAuthController(ManageAuthService manageAuthService) {
        this.manageAuthService = manageAuthService;
    }

    @PostMapping("/verify")
    @AuditLog(module = "system", action = "manage_pwd_verify", target = "manage_pwd")
    public R<Map<String, Object>> verify(@RequestBody Map<String, String> body) {
        LoginUser user = UserContext.require();
        LocalDateTime expireAt = manageAuthService.verify(user, body.get("password"));
        Map<String, Object> data = new HashMap<>();
        data.put("expireAt", expireAt.toString());
        return R.ok(data);
    }

    @GetMapping("/status")
    public R<Map<String, Object>> status() {
        LoginUser user = UserContext.require();
        LocalDateTime exp = manageAuthService.expireAt(user);
        Map<String, Object> data = new HashMap<>();
        data.put("verified", exp != null);
        data.put("expireAt", exp == null ? null : exp.toString());
        return R.ok(data);
    }

    @PostMapping("/logout")
    public R<Void> logout() {
        manageAuthService.clear(UserContext.require());
        return R.ok();
    }
}

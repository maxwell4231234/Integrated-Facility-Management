package com.company.pm.common.manage;

import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.api.ErrorCode;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 管理密码拦截器：被 @RequireManagePassword 标注的接口，必须处于 30 分钟管理态。
 */
@Component
public class ManagePasswordInterceptor implements HandlerInterceptor {

    private final ManageAuthService manageAuthService;

    public ManagePasswordInterceptor(ManageAuthService manageAuthService) {
        this.manageAuthService = manageAuthService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod hm)) {
            return true;
        }
        boolean required = AnnotatedElementUtils.hasAnnotation(hm.getMethod(), RequireManagePassword.class)
                || AnnotatedElementUtils.hasAnnotation(hm.getBeanType(), RequireManagePassword.class);
        if (!required) {
            return true;
        }
        LoginUser user = UserContext.get();
        if (user != null && manageAuthService.isVerified(user)) {
            return true;
        }
        throw new BizException(ErrorCode.MANAGE_PWD_REQUIRED, "该操作需要管理密码验证");
    }
}

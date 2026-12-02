package com.company.pm.common.security;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.ErrorCode;
import com.company.pm.common.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 功能权限拦截器：@RequirePermission(module, action)。
 * 未标注的接口只要求登录（登录由 Spring Security 保证）。
 */
@Component
public class PermissionInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod hm)) {
            return true;
        }
        RequirePermission ann = AnnotatedElementUtils.findMergedAnnotation(hm.getMethod(), RequirePermission.class);
        if (ann == null) {
            ann = AnnotatedElementUtils.findMergedAnnotation(hm.getBeanType(), RequirePermission.class);
        }
        if (ann == null) {
            return true;
        }
        LoginUser user = UserContext.require();
        if (!user.hasPerm(ann.module(), ann.action())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权限：" + ann.module() + ":" + ann.action());
        }
        return true;
    }
}

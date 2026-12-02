package com.company.pm.boot.config;

import com.company.pm.common.manage.ManagePasswordInterceptor;
import com.company.pm.common.security.PermissionInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final PermissionInterceptor permissionInterceptor;
    private final ManagePasswordInterceptor managePasswordInterceptor;

    public WebConfig(PermissionInterceptor permissionInterceptor,
                     ManagePasswordInterceptor managePasswordInterceptor) {
        this.permissionInterceptor = permissionInterceptor;
        this.managePasswordInterceptor = managePasswordInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permissionInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/system/auth/login")
                .order(1);
        registry.addInterceptor(managePasswordInterceptor)
                .addPathPatterns("/api/**")
                .order(2);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("Content-Disposition")
                .maxAge(3600);
    }
}

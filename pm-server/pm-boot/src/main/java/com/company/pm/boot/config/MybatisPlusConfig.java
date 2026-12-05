package com.company.pm.boot.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.company.pm.common.security.DataScopeHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 本地开发用 H2（MySQL 兼容模式），生产用 MySQL；分页方言由 app.db-type 决定。
 */
@Configuration
public class MybatisPlusConfig {

    @Value("${app.db-type:MYSQL}")
    private String dbType;

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // 数据范围必须排在最前：分页拦截器会生成 count SQL，范围条件要先进去才统计得对
        interceptor.addInnerInterceptor(new DataPermissionInterceptor(new DataScopeHandler()));
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.valueOf(dbType.toUpperCase()));
        pagination.setMaxLimit(20000L);
        interceptor.addInnerInterceptor(pagination);
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        return interceptor;
    }
}

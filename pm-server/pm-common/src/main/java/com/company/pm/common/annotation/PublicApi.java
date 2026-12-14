package com.company.pm.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 显式豁免：该接口**不需要功能权限**，登录即可（或完全公开）。
 *
 * <p>为什么需要它：{@code PermissionCatalogCheck} 在启动时会扫描所有接口，
 * 凡是没有 {@link RequirePermission} 又没标本注解的，**直接启动失败**。
 * 这样「以后新增的模块」不声明权限就上不了线，不会再出现接口裸奔半年没人发现的情况。
 *
 * <p>{@code reason} 必填，而且会被启动日志打印出来 —— 豁免必须是一个
 * 「写下来能说服人」的决定，而不是随手加的注解。
 *
 * <p>适用场景仅限：认证入口（登录/登出/我是谁）、健康检查、静态页面入口、
 * 登录即可的表单字典。**任何带业务数据的接口都不该用它。**
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface PublicApi {

    /** 为什么不需要功能权限（会打进启动日志，请写具体） */
    String reason();
}

package com.company.pm.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 功能权限校验。
 * action 取值见 {@link com.company.pm.common.base.PermissionAction}：
 * view / write / delete / import / export / template / manage / audit / execute。
 * 新增与修改用 write，删除与作废用 delete，manage 为历史并集动作。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    String module();

    String action() default "view";
}

package com.company.pm.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 审计标注。所有写操作必须标注，action 建议用英文动词：create/update/delete/publish/close/complete/import/export/verify。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditLog {

    String module();

    String action();

    /** 审计对象类型，如 annual_plan / monthly_task */
    String target() default "";
}

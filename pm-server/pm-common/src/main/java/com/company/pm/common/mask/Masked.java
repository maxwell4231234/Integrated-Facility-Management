package com.company.pm.common.mask;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记敏感字段，序列化时按当前登录用户的权限决定是否打码。
 *
 * <pre>
 *   &#64;Masked(module = "contract", type = MaskType.PHONE)
 *   private String phone;
 * </pre>
 *
 * <p>只作用于「出参」。入参（保存请求）不要加，否则会把掩码值存回库。
 * 导出 Excel 走的是 EasyExcel 的导出对象（{@code *ExportRow}），不经过 Jackson，
 * 所以导出侧要单独判断——这一批里合同/工程的导出已经做了同样的权限判断。
 */
@Target({ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@JacksonAnnotationsInside
@JsonSerialize(using = MaskedSerializer.class)
public @interface Masked {

    /** 模块编码，与 sys_permission.module_code 一致，如 contract / project */
    String module();

    MaskType type();
}

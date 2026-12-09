package com.zhiduoxing.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明后台接口所需的权限点，编码为 {@code <menu_code>:<action>}，如 course:update（API 设计 2.4）。
 * 未声明的后台接口只要求登录（如下拉选项、当前用户）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    String value();
}

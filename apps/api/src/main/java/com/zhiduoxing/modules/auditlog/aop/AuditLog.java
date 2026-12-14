package com.zhiduoxing.modules.auditlog.aop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明后台写接口要记录操作日志（API 设计 2.10），加在 Controller 方法上，由 {@link AuditLogAspect} 在业务执行后写入，成功和失败都记。 操作对象由
 * Service 通过 {@link AuditContext} 填写。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditLog {

    /** 操作模块，取权限点的 menu_code，如 role。 */
    String module();

    OperationType operationType();
}

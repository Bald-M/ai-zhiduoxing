package com.zhiduoxing.modules.auditlog.aop;

import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.web.ClientIpResolver;
import com.zhiduoxing.common.web.UniqueConstraintErrorResolver;
import com.zhiduoxing.modules.auditlog.mapper.OperationLogMapper;
import com.zhiduoxing.modules.auditlog.service.OperationLogRecord;
import com.zhiduoxing.modules.auditlog.service.OperationLogService;
import com.zhiduoxing.security.AdminPrincipal;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 后台写接口的操作日志（API 设计 2.10）。切在 Controller 方法上，业务事务此时已提交或回滚，失败日志不会被一起回滚。
 *
 * <p>参数校验失败（400）、未登录（401）、缺少权限点（403 FORBIDDEN）不记：前两者和权限拦截都发生在进入方法之前，切面不会执行；Service 内抛出的同类异常也跳过。
 * 业务规则拒绝的 403（如 SUPER_ADMIN_REQUIRED，越权操作超级管理员）记为失败，便于审计越权尝试。
 *
 * <p>导入接口（IMPORT）的业务失败一律记录，包括 400 的文件不合规、数据行校验失败（失败行写入 detail，需求 5.4）。
 */
@Aspect
@Component
class AuditLogAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditLogAspect.class);

    private static final Set<HttpStatus> UNLOGGED_STATUSES =
            Set.of(HttpStatus.BAD_REQUEST, HttpStatus.UNAUTHORIZED);

    private final OperationLogService operationLogService;
    private final OperationLogMapper operationLogMapper;
    private final UniqueConstraintErrorResolver uniqueConstraintErrorResolver;

    AuditLogAspect(
            OperationLogService operationLogService,
            OperationLogMapper operationLogMapper,
            UniqueConstraintErrorResolver uniqueConstraintErrorResolver) {
        this.operationLogService = operationLogService;
        this.operationLogMapper = operationLogMapper;
        this.uniqueConstraintErrorResolver = uniqueConstraintErrorResolver;
    }

    @Around("@annotation(auditLog)")
    Object around(ProceedingJoinPoint joinPoint, AuditLog auditLog) throws Throwable {
        AuditContext.Entry entry = AuditContext.begin();
        try {
            Object result = joinPoint.proceed();
            write(auditLog, entry, true, null);
            return result;
        } catch (Throwable ex) {
            failureMessage(ex, isImport(auditLog, entry))
                    .ifPresent(message -> write(auditLog, entry, false, message));
            throw ex;
        } finally {
            AuditContext.end();
        }
    }

    /** 与全局异常处理返回的 message 一致；不需要记日志的异常返回空。 */
    private Optional<String> failureMessage(Throwable ex, boolean importOperation) {
        if (ex instanceof BizException biz) {
            boolean unlogged =
                    (!importOperation
                                    && UNLOGGED_STATUSES.contains(biz.getErrorCode().httpStatus()))
                            || biz.getErrorCode() == CommonErrorCode.FORBIDDEN;
            return unlogged ? Optional.empty() : Optional.of(biz.getMessage());
        }
        if (ex instanceof ConstraintViolationException) {
            return Optional.empty();
        }
        ErrorCode errorCode = CommonErrorCode.INTERNAL_ERROR;
        if (ex instanceof DuplicateKeyException duplicate) {
            errorCode = uniqueConstraintErrorResolver.resolve(duplicate).orElse(errorCode);
        }
        return Optional.of(errorCode.defaultMessage());
    }

    private static boolean isImport(AuditLog auditLog, AuditContext.Entry entry) {
        OperationType type =
                entry.operationType != null ? entry.operationType : auditLog.operationType();
        return type == OperationType.IMPORT;
    }

    private void write(
            AuditLog auditLog, AuditContext.Entry entry, boolean success, String resultMessage) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !(authentication.getPrincipal() instanceof AdminPrincipal principal)) {
            return;
        }
        String operatorName;
        try {
            operatorName = operationLogMapper.selectOperatorName(principal.userId());
        } catch (RuntimeException ex) {
            // 日志写入失败不影响业务结果
            log.error("操作日志查询操作人失败：operatorId={}", principal.userId(), ex);
            operatorName = null;
        }
        String operator = operatorName != null ? operatorName : Long.toString(principal.userId());
        String operationType =
                (entry.operationType != null ? entry.operationType : auditLog.operationType())
                        .name();
        String clientIp = clientIp();
        List<AuditContext.Target> targets = entry.targets;
        if (targets == null || (targets.isEmpty() && !success)) {
            targets =
                    List.of(
                            new AuditContext.Target(
                                    entry.targetType,
                                    entry.targetId,
                                    entry.targetDesc,
                                    entry.detail));
        }
        for (AuditContext.Target target : targets) {
            operationLogService.record(
                    new OperationLogRecord(
                            principal.userId(),
                            operator,
                            auditLog.module(),
                            operationType,
                            target.targetType(),
                            target.targetId(),
                            target.targetDesc(),
                            success,
                            resultMessage,
                            target.detail(),
                            clientIp));
        }
    }

    private static String clientIp() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? ClientIpResolver.resolve(attrs.getRequest())
                : null;
    }
}

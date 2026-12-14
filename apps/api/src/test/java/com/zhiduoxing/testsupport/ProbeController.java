package com.zhiduoxing.testsupport;

import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.security.AdminPrincipal;
import com.zhiduoxing.security.AppPrincipal;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 只在测试中存在的探针接口，用于验证认证、权限、统一响应和异常处理。 */
@RestController
public class ProbeController {

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    public ProbeController(JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    @GetMapping("/api/app/probe")
    public ApiResponse<Long> appProbe(@AuthenticationPrincipal AppPrincipal principal) {
        return ApiResponse.ok(principal.studentId());
    }

    @GetMapping("/api/admin/probe")
    public ApiResponse<Long> adminProbe(@AuthenticationPrincipal AdminPrincipal principal) {
        return ApiResponse.ok(principal.userId());
    }

    @PostMapping("/api/admin/probe/course")
    @RequirePermission("course:update")
    public ApiResponse<Void> adminCourseUpdate() {
        return ApiResponse.ok();
    }

    /** 操作日志探针：先填写操作对象（multi 前缀为多对象），再按 outcome 成功或失败。rollback 在事务中写入一个角色后抛出业务异常，用于验证失败日志不随业务回滚。 */
    @PostMapping("/api/admin/probe/audit")
    @RequirePermission("course:update")
    @AuditLog(module = "course", operationType = OperationType.UPDATE)
    public ApiResponse<Void> audit(
            @Valid @RequestBody ProbeRequest request, @RequestParam String outcome) {
        AuditContext.setTarget("COURSE", 7L, request.name());
        AuditContext.setDetail(Map.of("before", 1, "after", 2));
        switch (outcome) {
            case "multi", "multi-conflict" ->
                    AuditContext.setTargets(
                            List.of(
                                    new AuditContext.Target(
                                            "COURSE", 1L, request.name() + "-1", null),
                                    new AuditContext.Target(
                                            "COURSE", 2L, request.name() + "-2", Map.of("n", 2))));
            case "multi-empty", "multi-empty-conflict" -> AuditContext.setTargets(List.of());
            default -> {
                // 单对象日志
            }
        }
        switch (outcome.replace("multi-empty-", "").replace("multi-", "")) {
            case "conflict" -> throw new BizException(ProbeErrorCodes.PROBE_CONFLICT);
            case "service-validation" -> throw new BizException(CommonErrorCode.VALIDATION_FAILED);
            case "service-forbidden" -> throw new BizException(CommonErrorCode.FORBIDDEN);
            case "unexpected" -> throw new IllegalStateException("internal detail");
            case "duplicate" -> duplicateRole();
            case "rollback" ->
                    transactionTemplate.executeWithoutResult(status -> {
                        jdbcTemplate.update(
                                "INSERT INTO sys_role (name, is_preset) VALUES (?, false)",
                                request.name());
                        throw new BizException(ProbeErrorCodes.PROBE_CONFLICT);
                    });
            default -> {
                // 成功
            }
        }
        return ApiResponse.ok();
    }

    @PostMapping("/api/app/probe/validation")
    public ApiResponse<String> validation(@Valid @RequestBody ProbeRequest request) {
        return ApiResponse.ok(request.name());
    }

    @GetMapping("/api/app/probe/echo")
    public ApiResponse<String> echo(@RequestParam String keyword) {
        return ApiResponse.ok(keyword);
    }

    /** 重复插入同名角色，触发已登记的唯一约束 uk_sys_role_name。 */
    @PostMapping("/api/app/probe/duplicate-role")
    public ApiResponse<Void> duplicateRole() {
        jdbcTemplate.update("INSERT INTO sys_role (name, is_preset) VALUES ('超级管理员', false)");
        return ApiResponse.ok();
    }

    /** 重复插入同一权限点，触发未登记的唯一约束。 */
    @PostMapping("/api/app/probe/duplicate-permission")
    public ApiResponse<Void> duplicatePermission() {
        jdbcTemplate.update(
                "INSERT INTO sys_permission (code, menu_code, menu_name, action, sort_order)"
                        + " SELECT code, menu_code, menu_name, action, sort_order FROM"
                        + " sys_permission LIMIT 1");
        return ApiResponse.ok();
    }

    @GetMapping("/api/app/probe/biz-error")
    public ApiResponse<Void> bizError() {
        throw new BizException(CommonErrorCode.NOT_FOUND, "课程不存在");
    }

    @GetMapping("/api/app/probe/unexpected-error")
    public ApiResponse<Void> unexpectedError() {
        throw new IllegalStateException("internal detail that must not leak");
    }

    @GetMapping("/api/app/probe/time")
    public ApiResponse<OffsetDateTime> time() {
        return ApiResponse.ok(OffsetDateTime.of(2026, 12, 8, 6, 20, 0, 0, ZoneOffset.UTC));
    }

    /** 探针业务错误码。 */
    enum ProbeErrorCodes implements ErrorCode {
        PROBE_CONFLICT;

        @Override
        public String code() {
            return name();
        }

        @Override
        public HttpStatus httpStatus() {
            return HttpStatus.CONFLICT;
        }

        @Override
        public String defaultMessage() {
            return "探针业务冲突";
        }
    }

    /** 校验探针请求体。 */
    public record ProbeRequest(@NotBlank String name, @Max(10) Integer count) {}
}

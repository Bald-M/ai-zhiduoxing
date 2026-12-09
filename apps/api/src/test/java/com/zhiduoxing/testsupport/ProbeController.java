package com.zhiduoxing.testsupport;

import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.security.AdminPrincipal;
import com.zhiduoxing.security.AppPrincipal;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 只在测试中存在的探针接口，用于验证认证、权限、统一响应和异常处理。 */
@RestController
public class ProbeController {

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

    @PostMapping("/api/app/probe/validation")
    public ApiResponse<Void> validation(@Valid @RequestBody ProbeRequest request) {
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

    /** 校验探针请求体。 */
    public record ProbeRequest(@NotBlank String name, @Max(10) Integer count) {}
}

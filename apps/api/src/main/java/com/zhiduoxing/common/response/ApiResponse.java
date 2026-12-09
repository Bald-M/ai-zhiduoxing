package com.zhiduoxing.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.web.TraceIdFilter;
import java.util.List;

/**
 * 统一响应结构（API 设计 2.5）。成功时 code 固定为 OK；errors 只在参数校验失败时出现。
 *
 * @param <T> 业务数据类型
 */
public record ApiResponse<T>(
        String code,
        String message,
        T data,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<ErrorItem> errors,
        String traceId) {

    public static final String SUCCESS_CODE = "OK";

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(SUCCESS_CODE, "成功", data, null, TraceIdFilter.currentTraceId());
    }

    public static ApiResponse<Void> ok() {
        return ok(null);
    }

    public static <T> ApiResponse<T> fail(
            ErrorCode errorCode, String message, T data, List<ErrorItem> errors) {
        return new ApiResponse<>(
                errorCode.code(), message, data, errors, TraceIdFilter.currentTraceId());
    }

    public static ApiResponse<Void> fail(ErrorCode errorCode) {
        return fail(errorCode, errorCode.defaultMessage(), null, null);
    }
}

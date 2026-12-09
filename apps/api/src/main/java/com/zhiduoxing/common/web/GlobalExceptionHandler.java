package com.zhiduoxing.common.web;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.error.UniqueConstraintErrorCodes;
import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.common.response.ErrorItem;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.postgresql.util.PSQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** 全局异常处理（API 设计 2.9）：把异常统一转换为错误码和统一响应，message 不含堆栈、SQL、内部类名； 未预期异常的完整堆栈只写服务端日志，可通过 traceId 关联。 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Map<String, ErrorCode> uniqueConstraintErrorCodes;

    public GlobalExceptionHandler(List<UniqueConstraintErrorCodes> uniqueConstraintMappings) {
        Map<String, ErrorCode> merged = new HashMap<>();
        uniqueConstraintMappings.forEach(mapping -> merged.putAll(mapping.mappings()));
        this.uniqueConstraintErrorCodes = Map.copyOf(merged);
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Object>> handleBiz(BizException ex) {
        return respond(ex.getErrorCode(), ex.getMessage(), ex.getData(), null);
    }

    /** 请求体（@RequestBody）和查询对象（@ModelAttribute）校验失败，一次返回全部字段错误。 */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResponse<Object>> handleBind(BindException ex) {
        List<ErrorItem> errors =
                ex.getFieldErrors().stream()
                        .map(error ->
                                ErrorItem.ofField(error.getField(), error.getDefaultMessage()))
                        .toList();
        return validationFailed(errors);
    }

    /** 方法参数（@RequestParam、@PathVariable 等）上的约束校验失败。 */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Object>> handleMethodValidation(
            HandlerMethodValidationException ex) {
        List<ErrorItem> errors =
                ex.getParameterValidationResults().stream()
                        .flatMap(result ->
                                result.getResolvableErrors().stream()
                                        .map(error ->
                                                ErrorItem.ofField(
                                                        result.getMethodParameter()
                                                                .getParameterName(),
                                                        error.getDefaultMessage())))
                        .toList();
        return validationFailed(errors);
    }

    /** Service 层 @Validated 校验失败。 */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleConstraintViolation(
            ConstraintViolationException ex) {
        List<ErrorItem> errors =
                ex.getConstraintViolations().stream()
                        .map(violation ->
                                ErrorItem.ofField(
                                        fieldPath(violation.getPropertyPath()),
                                        violation.getMessage()))
                        .toList();
        return validationFailed(errors);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Object>> handleMissingParameter(
            MissingServletRequestParameterException ex) {
        return validationFailed(List.of(ErrorItem.ofField(ex.getParameterName(), "不能为空")));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Object>> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex) {
        return validationFailed(List.of(ErrorItem.ofField(ex.getName(), "类型不正确")));
    }

    /** 请求体无法解析：字段类型错误按校验失败返回（API 设计 2.7），JSON 本身不合法返回 BAD_REQUEST。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handleNotReadable(
            HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof MismatchedInputException mismatch
                && !mismatch.getPath().isEmpty()) {
            return validationFailed(List.of(ErrorItem.ofField(jsonPath(mismatch), "类型不正确")));
        }
        return respond(CommonErrorCode.BAD_REQUEST, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleMethodNotSupported() {
        return respond(CommonErrorCode.METHOD_NOT_ALLOWED, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Object>> handleNoResource() {
        return respond(CommonErrorCode.NOT_FOUND, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Object>> handleUploadTooLarge() {
        return respond(CommonErrorCode.FILE_TOO_LARGE, null);
    }

    /** 唯一约束冲突：按约束名映射为业务错误码（409）；未登记的约束属于未预期错误。 */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiResponse<Object>> handleDuplicateKey(DuplicateKeyException ex) {
        ErrorCode errorCode = uniqueConstraintErrorCodes.get(constraintName(ex));
        if (errorCode == null) {
            return handleUnexpected(ex);
        }
        return respond(errorCode, null);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Object>> handleMissingPart(
            MissingServletRequestPartException ex) {
        return validationFailed(List.of(ErrorItem.ofField(ex.getRequestPartName(), "不能为空")));
    }

    /** 其余 Spring MVC 标准异常（如 415 媒体类型不支持、缺少请求头）保留其 HTTP 状态： 4xx 统一为 BAD_REQUEST，避免被兜底处理误报为 500。 */
    @ExceptionHandler(ErrorResponseException.class)
    public ResponseEntity<ApiResponse<Object>> handleSpringErrorResponse(
            ErrorResponseException ex) {
        return springErrorResponse(ex.getStatusCode());
    }

    @ExceptionHandler({
        HttpMediaTypeNotSupportedException.class,
        HttpMediaTypeNotAcceptableException.class,
        ServletRequestBindingException.class
    })
    public ResponseEntity<ApiResponse<Object>> handleSpringClientError(ErrorResponse ex) {
        return springErrorResponse(ex.getStatusCode());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleUnexpected(Exception ex) {
        log.error("未预期的服务端异常", ex);
        return respond(CommonErrorCode.INTERNAL_ERROR, null);
    }

    private ResponseEntity<ApiResponse<Object>> springErrorResponse(HttpStatusCode status) {
        if (status.is5xxServerError()) {
            return respond(CommonErrorCode.INTERNAL_ERROR, null);
        }
        CommonErrorCode errorCode = CommonErrorCode.BAD_REQUEST;
        return ResponseEntity.status(status)
                .body(ApiResponse.fail(errorCode, errorCode.defaultMessage(), null, null));
    }

    private ResponseEntity<ApiResponse<Object>> validationFailed(List<ErrorItem> errors) {
        return respond(
                CommonErrorCode.VALIDATION_FAILED,
                CommonErrorCode.VALIDATION_FAILED.defaultMessage(),
                null,
                errors);
    }

    private ResponseEntity<ApiResponse<Object>> respond(ErrorCode errorCode, Object data) {
        return respond(errorCode, errorCode.defaultMessage(), data, null);
    }

    private ResponseEntity<ApiResponse<Object>> respond(
            ErrorCode errorCode, String message, Object data, List<ErrorItem> errors) {
        return ResponseEntity.status(errorCode.httpStatus())
                .body(ApiResponse.fail(errorCode, message, data, errors));
    }

    private static String jsonPath(MismatchedInputException ex) {
        return ex.getPath().stream()
                .map(GlobalExceptionHandler::pathSegment)
                .collect(Collectors.joining())
                .replaceFirst("^\\.", "");
    }

    private static String pathSegment(JsonMappingException.Reference reference) {
        return reference.getFieldName() != null
                ? "." + reference.getFieldName()
                : "[" + reference.getIndex() + "]";
    }

    private static String constraintName(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof PSQLException psql && psql.getServerErrorMessage() != null) {
                return psql.getServerErrorMessage().getConstraint();
            }
        }
        return null;
    }

    /** 去掉方法名、参数名节点，保留对象内的字段路径，如 options[1].content。 */
    private static String fieldPath(Path propertyPath) {
        StringBuilder path = new StringBuilder();
        for (Path.Node node : propertyPath) {
            if (node.getKind() == ElementKind.METHOD || node.getKind() == ElementKind.PARAMETER) {
                continue;
            }
            if (node.getName() == null) {
                continue;
            }
            if (!path.isEmpty()) {
                path.append('.');
            }
            path.append(node.getName());
            if (node.getIndex() != null) {
                path.append('[').append(node.getIndex()).append(']');
            }
        }
        return path.toString();
    }
}

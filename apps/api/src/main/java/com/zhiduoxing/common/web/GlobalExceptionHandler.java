package com.zhiduoxing.common.web;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.common.response.ErrorItem;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** 全局异常处理（API 设计 2.9）：把异常统一转换为错误码和统一响应，message 不含堆栈、SQL、内部类名； 未预期异常的完整堆栈只写服务端日志，可通过 traceId 关联。 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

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
                                        lastPathNode(violation.getPropertyPath().toString()),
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

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleUnexpected(Exception ex) {
        log.error("未预期的服务端异常", ex);
        return respond(CommonErrorCode.INTERNAL_ERROR, null);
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

    private static String lastPathNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        return dot < 0 ? propertyPath : propertyPath.substring(dot + 1);
    }
}

package com.zhiduoxing.common.error;

import org.springframework.http.HttpStatus;

/** 通用错误码（API 设计 6.1）。 */
public enum CommonErrorCode implements ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "参数校验失败"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "请求格式不正确"),
    ORDER_IDS_MISMATCH(HttpStatus.BAD_REQUEST, "排序列表与当前数据不一致，请刷新后重试"),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "没有操作权限"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "资源不存在"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "不支持该请求方法"),
    FILE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "上传文件过大"),
    /** Excel 导入：文件格式、表头或行数不符（API 设计 2.12，各导入接口共用）。 */
    IMPORT_FILE_INVALID(HttpStatus.BAD_REQUEST, "导入文件不符合模板要求"),
    /** Excel 导入：有数据行校验失败，errors 列出全部失败行，整份不导入（已确认 A4）。 */
    IMPORT_ROWS_INVALID(HttpStatus.BAD_REQUEST, "导入文件中有数据行校验不通过，整份未导入"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "系统繁忙，请稍后重试"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "服务暂不可用");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    CommonErrorCode(HttpStatus httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }

    @Override
    public String defaultMessage() {
        return defaultMessage;
    }
}

package com.zhiduoxing.modules.catalog.error;

import com.zhiduoxing.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 学科管理错误码（API 设计 6.2）。 */
public enum SubjectErrorCode implements ErrorCode {
    SUBJECT_NAME_DUPLICATED(HttpStatus.CONFLICT, "学科名已存在"),
    SUBJECT_HAS_STAGES(HttpStatus.CONFLICT, "该学科下还有学科阶段，不能删除，可改为停用");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    SubjectErrorCode(HttpStatus httpStatus, String defaultMessage) {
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

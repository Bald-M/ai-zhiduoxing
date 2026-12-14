package com.zhiduoxing.modules.iam.error;

import com.zhiduoxing.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 后台登录错误码（API 设计 6.1）。 */
public enum AuthErrorCode implements ErrorCode {
    /** 账号不存在或密码错误，不区分具体原因。 */
    AUTH_LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "账号或密码错误"),
    /** 密码正确但账号已停用。 */
    AUTH_ACCOUNT_DISABLED(HttpStatus.FORBIDDEN, "账号已被停用");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    AuthErrorCode(HttpStatus httpStatus, String defaultMessage) {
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

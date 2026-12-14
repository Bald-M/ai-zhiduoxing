package com.zhiduoxing.modules.iam.error;

import com.zhiduoxing.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 角色管理错误码（API 设计 6.2）。 */
public enum RoleErrorCode implements ErrorCode {
    ROLE_NAME_DUPLICATED(HttpStatus.CONFLICT, "角色名已存在"),
    ROLE_PRESET_UNDELETABLE(HttpStatus.CONFLICT, "预置角色不能删除"),
    ROLE_IN_USE(HttpStatus.CONFLICT, "该角色有用户在使用，请先解除分配"),
    ROLE_SUPER_ADMIN_IMMUTABLE(HttpStatus.CONFLICT, "超级管理员角色拥有全部权限，不可修改");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    RoleErrorCode(HttpStatus httpStatus, String defaultMessage) {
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

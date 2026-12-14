package com.zhiduoxing.modules.iam.error;

import com.zhiduoxing.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 系统用户管理错误码（API 设计 6.2）。 */
public enum SysUserErrorCode implements ErrorCode {
    SYS_USER_USERNAME_DUPLICATED(HttpStatus.CONFLICT, "登录账号已存在"),
    SYS_USER_SELF_OPERATION(HttpStatus.CONFLICT, "不能停用或删除自己"),
    SYS_USER_NOT_DISABLED(HttpStatus.CONFLICT, "只有已停用的用户可删除"),
    /** 授予 / 取消超级管理员角色，或操作其他超级管理员（已确认 A7）。 */
    SUPER_ADMIN_REQUIRED(HttpStatus.FORBIDDEN, "需要超级管理员才能执行"),
    SUPER_ADMIN_LAST_ONE(HttpStatus.CONFLICT, "至少保留一个启用的超级管理员");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    SysUserErrorCode(HttpStatus httpStatus, String defaultMessage) {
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

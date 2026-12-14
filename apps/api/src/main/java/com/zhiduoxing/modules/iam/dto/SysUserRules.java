package com.zhiduoxing.modules.iam.dto;

/** 系统用户字段的校验规则（API 设计 2.2 通用字段限制）。 */
final class SysUserRules {

    static final String USERNAME_PATTERN = "^[A-Za-z0-9_]{4,32}$";
    static final String USERNAME_MESSAGE = "登录账号为 4–32 位字母、数字或下划线";
    static final String PASSWORD_PATTERN = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$";
    static final String PASSWORD_MESSAGE = "密码为 8–64 位，且必须同时包含字母和数字";
    static final String STATUS_PATTERN = "^(ENABLED|DISABLED)$";
    static final String STATUS_MESSAGE = "状态只能是 ENABLED 或 DISABLED";

    private SysUserRules() {}
}

package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.hibernate.validator.constraints.UniqueElements;

/**
 * 新增系统用户（ADM-69）。
 *
 * @param username 登录账号，4–32 位字母、数字、下划线，唯一
 * @param realName 姓名，1–32 字
 * @param password 初始密码，8–64 位，同时包含字母和数字，由操作人设置（已确认 A7）
 * @param roleIds 角色 ID，1–500 个且不重复
 * @param status ENABLED 启用、DISABLED 停用
 */
public record SysUserCreateRequest(
        @NotBlank
                @Pattern(
                        regexp = SysUserRules.USERNAME_PATTERN,
                        message = SysUserRules.USERNAME_MESSAGE)
                String username,
        @NotBlank @Size(max = 32) String realName,
        @NotBlank
                @Pattern(
                        regexp = SysUserRules.PASSWORD_PATTERN,
                        message = SysUserRules.PASSWORD_MESSAGE)
                String password,
        @NotEmpty @Size(max = 500) @UniqueElements List<@NotNull Long> roleIds,
        @NotNull
                @Pattern(
                        regexp = SysUserRules.STATUS_PATTERN,
                        message = SysUserRules.STATUS_MESSAGE)
                String status) {}

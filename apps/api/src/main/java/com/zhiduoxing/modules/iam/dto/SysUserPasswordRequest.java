package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 重置系统用户密码（ADM-72）：由操作人直接设置新密码并线下告知（已确认 A7）。
 *
 * @param newPassword 新密码，8–64 位，同时包含字母和数字
 */
public record SysUserPasswordRequest(
        @NotBlank
                @Pattern(
                        regexp = SysUserRules.PASSWORD_PATTERN,
                        message = SysUserRules.PASSWORD_MESSAGE)
                String newPassword) {}

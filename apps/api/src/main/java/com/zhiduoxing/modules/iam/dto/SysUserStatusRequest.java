package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 启用 / 停用系统用户（ADM-71）。
 *
 * @param status ENABLED 启用、DISABLED 停用
 */
public record SysUserStatusRequest(
        @NotNull
                @Pattern(
                        regexp = SysUserRules.STATUS_PATTERN,
                        message = SysUserRules.STATUS_MESSAGE)
                String status) {}

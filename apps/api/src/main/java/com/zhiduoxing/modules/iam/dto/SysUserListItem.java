package com.zhiduoxing.modules.iam.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 系统用户列表项（ADM-67）。
 *
 * @param userId 系统用户 ID
 * @param username 登录账号
 * @param realName 姓名
 * @param roles 角色，预置角色在前
 * @param status ENABLED 启用、DISABLED 停用
 * @param lastLoginAt 最近登录，从未登录为空
 * @param self 派生：是否当前登录用户
 */
public record SysUserListItem(
        long userId,
        String username,
        String realName,
        List<RoleSummary> roles,
        String status,
        OffsetDateTime lastLoginAt,
        boolean self) {}

package com.zhiduoxing.modules.iam.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 系统用户详情（ADM-68）。
 *
 * @param userId 系统用户 ID
 * @param username 登录账号
 * @param realName 姓名
 * @param status ENABLED 启用、DISABLED 停用
 * @param roleIds 已分配的角色 ID
 * @param lastLoginAt 最近登录，从未登录为空
 * @param createdAt 创建时间
 */
public record SysUserDetailResponse(
        long userId,
        String username,
        String realName,
        String status,
        List<Long> roleIds,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt) {}

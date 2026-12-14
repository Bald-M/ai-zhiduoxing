package com.zhiduoxing.modules.iam.dto;

import java.time.OffsetDateTime;

/**
 * 后台登录结果（ADM-01）。
 *
 * @param token 后台令牌
 * @param expiresAt 令牌过期时间
 * @param user 当前用户
 */
public record AdminLoginResponse(
        String token, OffsetDateTime expiresAt, CurrentUserResponse user) {}

package com.zhiduoxing.security;

import java.time.Instant;

/**
 * 新签发的令牌。
 *
 * @param token 令牌值
 * @param expiresAt 过期时间
 */
public record IssuedToken(String token, Instant expiresAt) {}

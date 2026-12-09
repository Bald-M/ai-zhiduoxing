package com.zhiduoxing.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/** 学员令牌：存放在 Redis，有效期 7 天，每次有效请求滑动续期；退出登录吊销当前令牌，被禁用时吊销全部令牌（架构 D8）。 */
@Service
public class AppTokenService {

    static final Duration TOKEN_TTL = Duration.ofDays(7);
    private static final String TOKEN_KEY_PREFIX = "auth:app:token:";
    private static final String STUDENT_TOKENS_KEY_PREFIX = "auth:app:student-tokens:";

    private final StringRedisTemplate redis;

    public AppTokenService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public IssuedToken issue(long studentId) {
        String token = TokenGenerator.newToken();
        String studentTokensKey = STUDENT_TOKENS_KEY_PREFIX + studentId;
        redis.opsForValue().set(TOKEN_KEY_PREFIX + token, Long.toString(studentId), TOKEN_TTL);
        redis.opsForSet().add(studentTokensKey, token);
        redis.expire(studentTokensKey, TOKEN_TTL);
        return new IssuedToken(token, Instant.now().plus(TOKEN_TTL));
    }

    /** 校验令牌，有效时滑动续期。 */
    public Optional<AppPrincipal> authenticate(String token) {
        String tokenKey = TOKEN_KEY_PREFIX + token;
        String studentId = redis.opsForValue().getAndExpire(tokenKey, TOKEN_TTL);
        if (studentId == null) {
            return Optional.empty();
        }
        redis.expire(STUDENT_TOKENS_KEY_PREFIX + studentId, TOKEN_TTL);
        return Optional.of(new AppPrincipal(Long.parseLong(studentId)));
    }

    public void revoke(String token) {
        String studentId = redis.opsForValue().getAndDelete(TOKEN_KEY_PREFIX + token);
        if (studentId != null) {
            redis.opsForSet().remove(STUDENT_TOKENS_KEY_PREFIX + studentId, token);
        }
    }

    /** 吊销该学员的全部令牌（禁用学员时调用）。 */
    public void revokeAll(long studentId) {
        String studentTokensKey = STUDENT_TOKENS_KEY_PREFIX + studentId;
        Set<String> tokens = redis.opsForSet().members(studentTokensKey);
        if (tokens != null && !tokens.isEmpty()) {
            redis.delete(tokens.stream().map(token -> TOKEN_KEY_PREFIX + token).toList());
        }
        redis.delete(studentTokensKey);
    }
}

package com.zhiduoxing.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.redis.connection.RedisStringCommands.SetOption;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.stereotype.Service;

/** 后台令牌：存放在 Redis，有效期 8 小时、不续期；会话中保存用户的权限并集。退出登录吊销当前令牌，被停用或删除时吊销全部令牌（架构 D8）。 与学员令牌分属不同键空间，互不通用。 */
@Service
public class AdminTokenService {

    static final Duration TOKEN_TTL = Duration.ofHours(8);
    private static final String TOKEN_KEY_PREFIX = "auth:admin:token:";
    private static final String USER_TOKENS_KEY_PREFIX = "auth:admin:user-tokens:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public AdminTokenService(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public IssuedToken issue(AdminPrincipal principal) {
        String token = TokenGenerator.newToken();
        String userTokensKey = USER_TOKENS_KEY_PREFIX + principal.userId();
        redis.opsForValue().set(TOKEN_KEY_PREFIX + token, toJson(principal), TOKEN_TTL);
        redis.opsForSet().add(userTokensKey, token);
        redis.expire(userTokensKey, TOKEN_TTL);
        return new IssuedToken(token, Instant.now().plus(TOKEN_TTL));
    }

    public Optional<AdminPrincipal> authenticate(String token) {
        String json = redis.opsForValue().get(TOKEN_KEY_PREFIX + token);
        return Optional.ofNullable(json).map(this::fromJson);
    }

    public void revoke(String token) {
        String json = redis.opsForValue().getAndDelete(TOKEN_KEY_PREFIX + token);
        if (json != null) {
            redis.opsForSet().remove(USER_TOKENS_KEY_PREFIX + fromJson(json).userId(), token);
        }
    }

    /** 吊销该用户的全部令牌（停用或删除系统用户时调用）。 */
    public void revokeAll(long userId) {
        String userTokensKey = USER_TOKENS_KEY_PREFIX + userId;
        Set<String> tokens = redis.opsForSet().members(userTokensKey);
        if (tokens != null && !tokens.isEmpty()) {
            redis.delete(tokens.stream().map(token -> TOKEN_KEY_PREFIX + token).toList());
        }
        redis.delete(userTokensKey);
    }

    /** 用新的权限集合改写该用户全部有效令牌的会话，保持各令牌剩余有效期不变（角色或角色权限变更时调用，API 设计 2.3）。 已过期的令牌不会被重新写入。 */
    public void refresh(AdminPrincipal principal) {
        Set<String> tokens = redis.opsForSet().members(USER_TOKENS_KEY_PREFIX + principal.userId());
        if (tokens == null || tokens.isEmpty()) {
            return;
        }
        byte[] json = toJson(principal).getBytes(StandardCharsets.UTF_8);
        redis.executePipelined(
                (RedisCallback<Object>)
                        connection -> {
                            for (String token : tokens) {
                                connection
                                        .stringCommands()
                                        .set(
                                                (TOKEN_KEY_PREFIX + token)
                                                        .getBytes(StandardCharsets.UTF_8),
                                                json,
                                                Expiration.keepTtl(),
                                                SetOption.ifPresent());
                            }
                            return null;
                        });
    }

    private String toJson(AdminPrincipal principal) {
        try {
            return objectMapper.writeValueAsString(principal);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("后台会话序列化失败", ex);
        }
    }

    private AdminPrincipal fromJson(String json) {
        try {
            return objectMapper.readValue(json, AdminPrincipal.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("后台会话反序列化失败", ex);
        }
    }
}

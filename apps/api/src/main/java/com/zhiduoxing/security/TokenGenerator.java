package com.zhiduoxing.security;

import java.security.SecureRandom;
import java.util.Base64;

/** 生成不透明令牌：32 字节随机值 Base64URL（API 设计 2.3）。 */
final class TokenGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32;

    private TokenGenerator() {}

    static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

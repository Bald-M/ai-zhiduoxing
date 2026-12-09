package com.zhiduoxing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/** 认证由 Redis 令牌完成，不使用 Spring Security 默认的内存用户。 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ZhiduoxingApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZhiduoxingApplication.class, args);
    }
}

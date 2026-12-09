package com.zhiduoxing.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 两套认证（架构 3.3、API 设计 2.3）：/api/app/** 只认学员令牌，/api/admin/** 只认后台令牌，令牌互不通用；
 * 其余路径（健康检查、接口文档）免认证。均为无状态接口，不使用 Session、CSRF 和表单登录。
 */
@Configuration
public class SecurityConfig implements WebMvcConfigurer {

    /** 学员端免登录接口：APP-01–03、APP-05–07。 */
    private static final String[] APP_PUBLIC_POST_PATHS = {
        "/api/app/auth/email-codes",
        "/api/app/auth/register",
        "/api/app/auth/login",
        "/api/app/auth/password-reset-emails",
        "/api/app/auth/password-reset-tokens/verification",
        "/api/app/auth/password-resets",
    };

    /** 后台免登录接口：ADM-01。 */
    private static final String ADMIN_LOGIN_PATH = "/api/admin/auth/login";

    private final SecurityErrorResponder errorResponder;
    private final PermissionInterceptor permissionInterceptor;

    public SecurityConfig(
            SecurityErrorResponder errorResponder, PermissionInterceptor permissionInterceptor) {
        this.errorResponder = errorResponder;
        this.permissionInterceptor = permissionInterceptor;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    @Order(1)
    public SecurityFilterChain appSecurityFilterChain(
            HttpSecurity http, AppTokenService appTokenService) throws Exception {
        return statelessApi(http.securityMatcher("/api/app/**"))
                .addFilterBefore(
                        new BearerTokenAuthenticationFilter(appTokenService::authenticate),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth ->
                        auth.requestMatchers(HttpMethod.POST, APP_PUBLIC_POST_PATHS)
                                .permitAll()
                                .anyRequest()
                                .authenticated())
                .build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain adminSecurityFilterChain(
            HttpSecurity http, AdminTokenService adminTokenService) throws Exception {
        return statelessApi(http.securityMatcher("/api/admin/**"))
                .addFilterBefore(
                        new BearerTokenAuthenticationFilter(adminTokenService::authenticate),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth ->
                        auth.requestMatchers(HttpMethod.POST, ADMIN_LOGIN_PATH)
                                .permitAll()
                                .anyRequest()
                                .authenticated())
                .build();
    }

    @Bean
    @Order(3)
    public SecurityFilterChain publicSecurityFilterChain(HttpSecurity http) throws Exception {
        return statelessApi(http)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permissionInterceptor).addPathPatterns("/api/admin/**");
    }

    private HttpSecurity statelessApi(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(handling ->
                        handling.authenticationEntryPoint(errorResponder)
                                .accessDeniedHandler(errorResponder));
    }
}

package com.zhiduoxing.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zhiduoxing.testsupport.IntegrationTest;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class AuthenticationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AppTokenService appTokenService;
    @Autowired private AdminTokenService adminTokenService;
    @Autowired private StringRedisTemplate redis;

    @Test
    void appEndpointWithoutTokenReturns401InUnifiedFormat() throws Exception {
        mockMvc.perform(get("/api/app/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void appTokenAuthenticatesOnAppEndpoints() throws Exception {
        String token = appTokenService.issue(101L).token();

        mockMvc.perform(get("/api/app/probe").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data").value(101));
    }

    @Test
    void tokensAreNotInterchangeableBetweenAppAndAdmin() throws Exception {
        String appToken = appTokenService.issue(102L).token();
        String adminToken = adminTokenService.issue(new AdminPrincipal(1L, true, Set.of())).token();

        mockMvc.perform(get("/api/admin/probe").header("Authorization", "Bearer " + appToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/app/probe").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenInQueryParameterIsNotAccepted() throws Exception {
        String token = appTokenService.issue(103L).token();

        mockMvc.perform(get("/api/app/probe").param("token", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicAuthEndpointsDoNotRequireToken() throws Exception {
        // 学员端接口尚未实现，返回 404 说明请求已通过认证层
        mockMvc.perform(post("/api/app/auth/login"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // 后台登录已实现：缺少请求体返回 400 而不是 401，说明请求已通过认证层
        mockMvc.perform(post("/api/admin/auth/login")).andExpect(status().isBadRequest());
    }

    @Test
    void appTokenSlidesExpirationOnEachValidRequest() {
        String token = appTokenService.issue(104L).token();
        String tokenKey = "auth:app:token:" + token;
        redis.expire(tokenKey, Duration.ofMinutes(1));

        assertThat(appTokenService.authenticate(token)).isPresent();

        assertThat(redis.getExpire(tokenKey)).isGreaterThan(Duration.ofDays(6).toSeconds());
    }

    @Test
    void adminTokenExpiresAfterEightHoursWithoutSliding() {
        String token = adminTokenService.issue(new AdminPrincipal(2L, false, Set.of())).token();
        String tokenKey = "auth:admin:token:" + token;
        redis.expire(tokenKey, Duration.ofMinutes(1));

        assertThat(adminTokenService.authenticate(token)).isPresent();

        assertThat(redis.getExpire(tokenKey)).isLessThanOrEqualTo(60L);
    }

    @Test
    void revokedTokensAreRejected() throws Exception {
        String revoked = appTokenService.issue(105L).token();
        String revokedByUser1 = appTokenService.issue(106L).token();
        String revokedByUser2 = appTokenService.issue(106L).token();
        String adminRevoked =
                adminTokenService.issue(new AdminPrincipal(3L, true, Set.of())).token();

        appTokenService.revoke(revoked);
        appTokenService.revokeAll(106L);
        adminTokenService.revokeAll(3L);

        for (String token : new String[] {revoked, revokedByUser1, revokedByUser2}) {
            mockMvc.perform(get("/api/app/probe").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(get("/api/admin/probe").header("Authorization", "Bearer " + adminRevoked))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminPermissionIsCheckedPerEndpoint() throws Exception {
        String noPermission =
                adminTokenService
                        .issue(new AdminPrincipal(4L, false, Set.of("course:view")))
                        .token();
        String withPermission =
                adminTokenService
                        .issue(new AdminPrincipal(5L, false, Set.of("course:update")))
                        .token();
        String superAdmin = adminTokenService.issue(new AdminPrincipal(6L, true, Set.of())).token();

        mockMvc.perform(
                        post("/api/admin/probe/course")
                                .header("Authorization", "Bearer " + noPermission))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(
                        post("/api/admin/probe/course")
                                .header("Authorization", "Bearer " + withPermission))
                .andExpect(status().isOk());
        mockMvc.perform(
                        post("/api/admin/probe/course")
                                .header("Authorization", "Bearer " + superAdmin))
                .andExpect(status().isOk());
        // 未声明权限点的后台接口只要求登录
        mockMvc.perform(get("/api/admin/probe").header("Authorization", "Bearer " + noPermission))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(4));
    }
}

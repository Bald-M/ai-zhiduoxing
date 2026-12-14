package com.zhiduoxing.modules.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.modules.iam.service.AdminSessionService;
import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** 角色权限变更后刷新已登录会话中的权限集合（API 设计 2.3）。 */
@IntegrationTest
class AdminSessionRefreshTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private AdminSessionService adminSessionService;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private StringRedisTemplate redis;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void refreshRewritesAllSessionsOfUserAndKeepsTtl() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "course:view");
        long userId = adminAccounts.createUser("刘洋");
        adminAccounts.assignRole(userId, roleId);
        String first = adminAccounts.bearerOf(userId);
        String second = adminAccounts.bearerOf(userId);
        Long ttlBefore = redis.getExpire(tokenKey(first));

        grant(roleId, "course:update");
        adminSessionService.refreshPermissions(List.of(userId));

        assertThat(permissions(first)).containsExactly("course:view", "course:update");
        assertThat(permissions(second)).containsExactly("course:view", "course:update");
        assertThat(redis.getExpire(tokenKey(first))).isPositive().isLessThanOrEqualTo(ttlBefore);
        mockMvc.perform(post("/api/admin/probe/course").header("Authorization", first))
                .andExpect(status().isOk());
    }

    @Test
    void refreshInsideRolledBackTransactionLeavesSessionUntouched() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "course:view");
        long userId = adminAccounts.createUser("张婷");
        adminAccounts.assignRole(userId, roleId);
        String bearer = adminAccounts.bearerOf(userId);

        transactionTemplate.executeWithoutResult(status -> {
            grant(roleId, "course:update");
            adminSessionService.refreshPermissions(List.of(userId));
            status.setRollbackOnly();
        });

        assertThat(permissions(bearer)).containsExactly("course:view");
    }

    @Test
    void refreshDoesNotResurrectRevokedSessions() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "course:view");
        long userId = adminAccounts.createUser("陈晨");
        adminAccounts.assignRole(userId, roleId);
        String bearer = adminAccounts.bearerOf(userId);
        mockMvc.perform(post("/api/admin/auth/logout").header("Authorization", bearer))
                .andExpect(status().isOk());

        adminSessionService.refreshPermissions(List.of(userId));

        assertThat(redis.hasKey(tokenKey(bearer))).isFalse();
    }

    private void grant(long roleId, String code) {
        jdbcTemplate.update(
                "INSERT INTO sys_role_permission (role_id, permission_id)"
                        + " SELECT ?, id FROM sys_permission WHERE code = ?",
                roleId,
                code);
    }

    private List<String> permissions(String bearer) throws Exception {
        String body =
                mockMvc.perform(get("/api/admin/auth/me").header("Authorization", bearer))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode permissions = objectMapper.readTree(body).at("/data/permissions");
        return objectMapper.convertValue(
                permissions,
                objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
    }

    private static String tokenKey(String bearer) {
        return "auth:admin:token:" + bearer.substring("Bearer ".length());
    }

    private static String uniqueName() {
        return "角色-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

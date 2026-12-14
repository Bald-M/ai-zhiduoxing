package com.zhiduoxing.modules.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zhiduoxing.security.AdminTokenService;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 登录与停用、删除、重置密码并发：校验密码后、签发令牌前账号发生变化时，签发的令牌必须作废（API 设计 2.3）。 */
@IntegrationTest
class AdminLoginRaceTest {

    private static final String PASSWORD = "Passw0rd123";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private StringRedisTemplate redis;
    @MockitoSpyBean private AdminTokenService adminTokenService;

    @Test
    void disabledBetweenPasswordCheckAndIssueGetsNoUsableToken() throws Exception {
        String username = newUser();
        changeDuringIssue("UPDATE sys_user SET status = 'DISABLED' WHERE username = ?", username);

        login(username)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_ACCOUNT_DISABLED"));
        assertNoLiveToken(username);
    }

    @Test
    void passwordResetBetweenPasswordCheckAndIssueGetsNoUsableToken() throws Exception {
        String username = newUser();
        changeDuringIssue(
                "UPDATE sys_user SET password_hash = '"
                        + passwordEncoder.encode("Other12345")
                        + "' WHERE username = ?",
                username);

        login(username)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_LOGIN_FAILED"));
        assertNoLiveToken(username);
    }

    private void changeDuringIssue(String sql, String username) {
        doAnswer(
                        invocation -> {
                            jdbcTemplate.update(sql, username);
                            return invocation.callRealMethod();
                        })
                .when(adminTokenService)
                .issue(any());
    }

    private void assertNoLiveToken(String username) {
        Long userId =
                jdbcTemplate.queryForObject(
                        "SELECT id FROM sys_user WHERE username = ?", Long.class, username);
        assertThat(redis.opsForSet().members("auth:admin:user-tokens:" + userId)).isEmpty();
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT last_login_at FROM sys_user WHERE id = ?",
                                OffsetDateTime.class,
                                userId))
                .isNull();
    }

    private String newUser() {
        String username = "r" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long userId =
                jdbcTemplate.queryForObject(
                        "INSERT INTO sys_user (username, password_hash, real_name, status)"
                                + " VALUES (?, ?, '并发', 'ENABLED') RETURNING id",
                        Long.class,
                        username,
                        passwordEncoder.encode(PASSWORD));
        jdbcTemplate.update(
                "INSERT INTO sys_user_role (user_id, role_id)"
                        + " SELECT ?, id FROM sys_role WHERE code = 'CONTENT_OPERATOR'",
                userId);
        return username;
    }

    private ResultActions login(String username) throws Exception {
        return mockMvc.perform(
                post("/api/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"username\":\""
                                        + username
                                        + "\",\"password\":\""
                                        + PASSWORD
                                        + "\"}"));
    }
}

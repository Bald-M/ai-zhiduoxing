package com.zhiduoxing.modules.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.security.AppTokenService;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 后台登录、退出、当前用户（ADM-01–03）与登录日志。各用例使用独立账号，互不影响。 */
@IntegrationTest
class AdminAuthTest {

    private static final String PASSWORD = "Passw0rd123";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private AppTokenService appTokenService;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void initialSuperAdminLogsInWithAllPermissions() throws Exception {
        int permissionCount =
                jdbcTemplate.queryForObject("SELECT count(*) FROM sys_permission", Integer.class);

        login("test_admin", "TestAdmin123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.expiresAt", endsWith("+08:00")))
                .andExpect(jsonPath("$.data.user.username").value("test_admin"))
                .andExpect(jsonPath("$.data.user.superAdmin").value(true))
                .andExpect(jsonPath("$.data.user.roles[0].code").value("SUPER_ADMIN"))
                .andExpect(jsonPath("$.data.user.permissions.length()").value(permissionCount));
    }

    @Test
    void loginSucceedsAndMeReturnsPermissionUnionOfAllRoles() throws Exception {
        long userId = createUser("multi_role", "刘洋", "ENABLED");
        assignRole(userId, "CONTENT_OPERATOR");
        assignRole(userId, "STUDENT_OPERATOR");

        String token =
                loginToken(
                        login("multi_role", PASSWORD)
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.user.realName").value("刘洋"))
                                .andExpect(jsonPath("$.data.user.superAdmin").value(false)));

        JsonNode me =
                data(
                        mockMvc.perform(
                                        get("/api/admin/auth/me")
                                                .header("Authorization", "Bearer " + token))
                                .andExpect(status().isOk()));
        assertThat(me.get("id").asLong()).isEqualTo(userId);
        assertThat(me.get("roles"))
                .extracting(role -> role.get("code").asText())
                .containsExactly("CONTENT_OPERATOR", "STUDENT_OPERATOR");
        assertThat(me.get("permissions"))
                .extracting(JsonNode::asText)
                .contains("course:update", "route:view", "student:toggle", "dashboard:view")
                .doesNotContain("sys_user:view", "practice_question:view");
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT last_login_at IS NOT NULL FROM sys_user WHERE id = ?",
                                Boolean.class,
                                userId))
                .isTrue();
    }

    @Test
    void wrongPasswordAndUnknownAccountReturnSameError() throws Exception {
        createUser("wrong_pwd", "王敏", "ENABLED");

        login("wrong_pwd", "Wrong12345")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_LOGIN_FAILED"))
                .andExpect(jsonPath("$.message").value("账号或密码错误"));
        login("no_such_user", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_LOGIN_FAILED"))
                .andExpect(jsonPath("$.message").value("账号或密码错误"));
    }

    @Test
    void disabledAccountIsRejectedOnlyWithCorrectPassword() throws Exception {
        createUser("disabled_user", "周婷", "DISABLED");

        login("disabled_user", PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_ACCOUNT_DISABLED"));
        // 密码错误时不暴露账号已停用
        login("disabled_user", "Wrong12345")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_LOGIN_FAILED"));
    }

    @Test
    void logoutRevokesCurrentToken() throws Exception {
        createUser("logout_user", "陈晨", "ENABLED");
        String token = loginToken(login("logout_user", PASSWORD));

        mockMvc.perform(post("/api/admin/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"));

        mockMvc.perform(get("/api/admin/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void invalidOrForeignTokensAreRejectedWith401() throws Exception {
        String appToken = appTokenService.issue(201L).token();

        mockMvc.perform(get("/api/admin/auth/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/auth/me").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/auth/me").header("Authorization", "Bearer " + appToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mockMvc.perform(
                        post("/api/admin/auth/logout")
                                .header("Authorization", "Bearer " + appToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginSuccessAndFailuresAreWrittenToOperationLog() throws Exception {
        long userId = createUser("log_user", "赵磊", "ENABLED");
        long disabledId = createUser("log_disabled", "孙悦", "DISABLED");

        login("log_user", PASSWORD, "10.1.2.3").andExpect(status().isOk());
        login("log_user", "Wrong12345", "10.1.2.4").andExpect(status().isUnauthorized());
        login("log_ghost", PASSWORD, "10.1.2.5").andExpect(status().isUnauthorized());
        login("log_disabled", PASSWORD, "10.1.2.6").andExpect(status().isForbidden());

        assertThat(loginLogs("log_user", "赵磊"))
                .containsExactly(
                        Map.of(
                                "operator_id", userId,
                                "target_id", userId,
                                "target_desc", "log_user",
                                "operator_name", "赵磊",
                                "result", "SUCCESS",
                                "result_message", "",
                                "client_ip", "10.1.2.3"),
                        Map.of(
                                "operator_id", userId,
                                "target_id", userId,
                                "target_desc", "log_user",
                                "operator_name", "log_user",
                                "result", "FAILURE",
                                "result_message", "账号或密码错误",
                                "client_ip", "10.1.2.4"));
        assertThat(loginLogs("log_ghost"))
                .containsExactly(
                        Map.of(
                                "operator_id", 0L,
                                "target_id", 0L,
                                "target_desc", "log_ghost",
                                "operator_name", "log_ghost",
                                "result", "FAILURE",
                                "result_message", "账号或密码错误",
                                "client_ip", "10.1.2.5"));
        assertThat(loginLogs("log_disabled"))
                .containsExactly(
                        Map.of(
                                "operator_id", disabledId,
                                "target_id", disabledId,
                                "target_desc", "log_disabled",
                                "operator_name", "log_disabled",
                                "result", "FAILURE",
                                "result_message", "账号已被停用",
                                "client_ip", "10.1.2.6"));
    }

    @Test
    void invalidRealIpHeaderFallsBackToRemoteAddressAndStillLogs() throws Exception {
        login("bad_ip_ghost", PASSWORD, "1.2.3.4.5").andExpect(status().isUnauthorized());
        login("bad_ip_ghost", PASSWORD, "abc").andExpect(status().isUnauthorized());

        assertThat(loginLogs("bad_ip_ghost"))
                .extracting(row -> row.get("client_ip"))
                .containsExactly("127.0.0.1", "127.0.0.1");
    }

    @Test
    void malformedRequestIsRejectedWithoutLogging() throws Exception {
        mockMvc.perform(
                        post("/api/admin/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"username\":\"blank_pwd\",\"password\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(loginLogs("blank_pwd")).isEmpty();
    }

    private ResultActions login(String username, String password) throws Exception {
        return login(username, password, null);
    }

    private ResultActions login(String username, String password, String realIp) throws Exception {
        var request =
                post("/api/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                objectMapper.writeValueAsString(
                                        Map.of("username", username, "password", password)));
        if (realIp != null) {
            request.header("X-Real-IP", realIp);
        }
        return mockMvc.perform(request);
    }

    private String loginToken(ResultActions result) throws Exception {
        return data(result).get("token").asText();
    }

    private JsonNode data(ResultActions result) throws Exception {
        return objectMapper
                .readTree(result.andReturn().getResponse().getContentAsString())
                .get("data");
    }

    private long createUser(String username, String realName, String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO sys_user (username, password_hash, real_name, status)"
                        + " VALUES (?, ?, ?, ?) RETURNING id",
                Long.class,
                username,
                passwordEncoder.encode(PASSWORD),
                realName,
                status);
    }

    private void assignRole(long userId, String roleCode) {
        jdbcTemplate.update(
                "INSERT INTO sys_user_role (user_id, role_id)"
                        + " SELECT ?, id FROM sys_role WHERE code = ?",
                userId,
                roleCode);
    }

    /** 按操作人名称取 LOGIN 日志，空值转为 0 / 空串以便整体比较。 */
    private List<Map<String, Object>> loginLogs(String... operatorNames) {
        return jdbcTemplate
                .queryForList(
                        "SELECT coalesce(operator_id, 0) AS operator_id, operator_name, result,"
                                + " coalesce(target_id, 0) AS target_id, target_desc,"
                                + " coalesce(result_message, '') AS result_message,"
                                + " host(client_ip) AS client_ip"
                                + " FROM sys_operation_log"
                                + " WHERE module = 'sys_user' AND operation_type = 'LOGIN'"
                                + " AND target_type = 'SYS_USER' AND operator_name = ANY(?)"
                                + " ORDER BY id",
                        (Object) operatorNames)
                .stream()
                .map(Map::copyOf)
                .toList();
    }
}

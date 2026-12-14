package com.zhiduoxing.modules.auditlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 通用操作日志切面（API 设计 2.10）：写接口成功、失败都记；400、401 和缺少权限点的 403 不记，业务规则拒绝的 403 记为失败。经测试探针接口
 * /api/admin/probe/audit 验证。
 */
@IntegrationTest
class AuditLogTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AdminAccounts adminAccounts;

    @Test
    void successIsLoggedWithOperatorTargetDetailAndIp() throws Exception {
        long userId = adminAccounts.createUser("王敏");
        adminAccounts.assignRole(userId, adminAccounts.presetRoleId("CONTENT_OPERATOR"));
        String name = uniqueName();

        audit(adminAccounts.bearerOf(userId), name, "ok", "10.9.8.7").andExpect(status().isOk());

        assertThat(logsOf(name))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row)
                            .containsEntry("operator_id", userId)
                            .containsEntry("operator_name", "王敏")
                            .containsEntry("module", "course")
                            .containsEntry("operation_type", "UPDATE")
                            .containsEntry("target_type", "COURSE")
                            .containsEntry("target_id", 7L)
                            .containsEntry("result", "SUCCESS")
                            .containsEntry("client_ip", "10.9.8.7");
                    assertThat(row.get("result_message")).isNull();
                    assertThat(row.get("detail").toString())
                            .contains("\"before\": 1")
                            .contains("\"after\": 2");
                });
    }

    @Test
    void businessFailureIsLoggedWithResponseMessage() throws Exception {
        String name = uniqueName();

        audit(superAdmin(), name, "conflict", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("探针业务冲突"));

        assertThat(logsOf(name))
                .singleElement()
                .satisfies(row ->
                        assertThat(row)
                                .containsEntry("result", "FAILURE")
                                .containsEntry("result_message", "探针业务冲突")
                                .containsEntry("target_type", "COURSE"));
    }

    @Test
    void failureLogSurvivesBusinessRollback() throws Exception {
        String name = uniqueName();

        audit(superAdmin(), name, "rollback", null).andExpect(status().isConflict());

        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM sys_role WHERE name = ?",
                                Integer.class,
                                name))
                .isZero();
        assertThat(logsOf(name)).extracting(row -> row.get("result")).containsExactly("FAILURE");
    }

    @Test
    void unexpectedAndDuplicateKeyFailuresAreLoggedWithPublicMessages() throws Exception {
        String unexpected = uniqueName();
        String duplicate = uniqueName();

        audit(superAdmin(), unexpected, "unexpected", null)
                .andExpect(status().isInternalServerError());
        audit(superAdmin(), duplicate, "duplicate", null).andExpect(status().isConflict());

        assertThat(logsOf(unexpected))
                .extracting(row -> row.get("result_message"))
                .containsExactly("系统繁忙，请稍后重试");
        assertThat(logsOf(duplicate))
                .extracting(row -> row.get("result_message"))
                .containsExactly("角色名已存在");
    }

    @Test
    void validationUnauthenticatedAndForbiddenAreNotLogged() throws Exception {
        String name = uniqueName();
        String noPermission =
                adminAccounts.newUserWithRole("周婷", adminAccounts.presetRoleId("QUESTION_EDITOR"));

        // 400：请求体校验失败；Service 抛出的 400 / 403 同样不记
        mockMvc.perform(
                        post("/api/admin/probe/audit")
                                .param("outcome", "ok")
                                .header("Authorization", superAdmin())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"  \",\"count\":0}"))
                .andExpect(status().isBadRequest());
        audit(superAdmin(), name, "service-validation", null).andExpect(status().isBadRequest());
        audit(superAdmin(), name, "service-forbidden", null).andExpect(status().isForbidden());
        // 401：未登录
        audit(null, name, "ok", null).andExpect(status().isUnauthorized());
        // 403：缺少 course:update
        audit(noPermission, name, "ok", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(logsOf(name)).isEmpty();
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM sys_operation_log WHERE target_desc = '  '",
                                Integer.class))
                .isZero();
    }

    @Test
    void multipleTargetsAreLoggedOneEachAndEmptyTargetsSkipSuccessLog() throws Exception {
        String name = uniqueName();

        audit(superAdmin(), name, "multi", null).andExpect(status().isOk());
        audit(superAdmin(), name, "multi-conflict", null).andExpect(status().isConflict());

        assertThat(
                        jdbcTemplate.queryForList(
                                "SELECT target_id, target_desc, result, detail::text AS detail"
                                        + " FROM sys_operation_log WHERE target_desc LIKE ? ORDER BY id",
                                name + "-%"))
                .extracting(row -> row.get("target_desc") + "/" + row.get("result"))
                .containsExactly(
                        name + "-1/SUCCESS",
                        name + "-2/SUCCESS",
                        name + "-1/FAILURE",
                        name + "-2/FAILURE");
        assertThat(logsOf(name)).isEmpty();

        // 没有对象变化：成功不记；失败仍记一条，带 setTarget 填写的对象
        long userId = adminAccounts.createUser("超管");
        adminAccounts.assignRole(userId, adminAccounts.presetRoleId("SUPER_ADMIN"));
        String bearer = adminAccounts.bearerOf(userId);
        audit(bearer, name, "multi-empty", null).andExpect(status().isOk());
        audit(bearer, name, "multi-empty-conflict", null).andExpect(status().isConflict());
        assertThat(
                        jdbcTemplate.queryForList(
                                "SELECT result, target_desc FROM sys_operation_log WHERE operator_id = ?",
                                userId))
                .singleElement()
                .satisfies(row ->
                        assertThat(row)
                                .containsEntry("result", "FAILURE")
                                .containsEntry("target_desc", name));
    }

    private String superAdmin() {
        return adminAccounts.newUserWithRole("超管", adminAccounts.presetRoleId("SUPER_ADMIN"));
    }

    private ResultActions audit(String bearer, String name, String outcome, String realIp)
            throws Exception {
        var request =
                post("/api/admin/probe/audit")
                        .param("outcome", outcome)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}");
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        if (realIp != null) {
            request.header("X-Real-IP", realIp);
        }
        return mockMvc.perform(request);
    }

    private List<Map<String, Object>> logsOf(String targetDesc) {
        return jdbcTemplate.queryForList(
                "SELECT operator_id, operator_name, module, operation_type, target_type, target_id,"
                        + " result, result_message, detail, host(client_ip) AS client_ip"
                        + " FROM sys_operation_log WHERE target_desc = ? ORDER BY id",
                targetDesc);
    }

    private static String uniqueName() {
        return "探针-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

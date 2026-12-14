package com.zhiduoxing.modules.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 系统用户管理（ADM-67–73、ADM-90）：业务规则、超级管理员保护、令牌吊销与会话刷新、操作日志、权限。 */
@IntegrationTest
class SysUserManagementTest {

    private static final String PASSWORD = "Passw0rd123";
    private static final String[] ALL_SYS_USER_PERMISSIONS = {
        "sys_user:view", "sys_user:create", "sys_user:update", "sys_user:toggle", "sys_user:delete"
    };

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private ObjectMapper objectMapper;

    private long superAdminRoleId;
    private long superAdminId;
    private String superAdmin;

    @BeforeEach
    void setUp() {
        superAdminRoleId = adminAccounts.presetRoleId("SUPER_ADMIN");
        superAdminId = adminAccounts.createUser("王敏");
        adminAccounts.assignRole(superAdminId, superAdminRoleId);
        superAdmin = adminAccounts.bearerOf(superAdminId);
    }

    // ---------- 查询 ----------

    @Test
    void listFiltersPagesAndMarksSelf() throws Exception {
        String tag = uniqueTag();
        long liu =
                createViaApi(
                        tag + "liu",
                        "刘洋" + tag,
                        "ENABLED",
                        roleId("CONTENT_OPERATOR"),
                        roleId("QUESTION_EDITOR"));
        long zhou = createViaApi(tag + "zhou", "周静" + tag, "DISABLED", roleId("CONTENT_OPERATOR"));

        JsonNode page =
                data(
                        perform(get("/api/admin/sys-users").param("keyword", tag), superAdmin)
                                .andExpect(status().isOk()));
        assertThat(page.get("total").asLong()).isEqualTo(2);
        assertThat(page.get("items"))
                .extracting(item -> item.get("userId").asLong())
                .containsExactly(liu, zhou);
        JsonNode first = page.get("items").get(0);
        assertThat(first.get("username").asText()).isEqualTo(tag + "liu");
        assertThat(first.get("status").asText()).isEqualTo("ENABLED");
        assertThat(first.get("self").asBoolean()).isFalse();
        assertThat(first.get("lastLoginAt").isNull()).isTrue();
        assertThat(first.get("roles"))
                .extracting(role -> role.get("code").asText())
                .containsExactly("CONTENT_OPERATOR", "QUESTION_EDITOR");

        JsonNode disabledOnly =
                data(
                        perform(
                                        get("/api/admin/sys-users")
                                                .param("keyword", "周静" + tag)
                                                .param("status", "DISABLED"),
                                        superAdmin)
                                .andExpect(status().isOk()));
        assertThat(disabledOnly.get("items"))
                .extracting(item -> item.get("userId").asLong())
                .containsExactly(zhou);

        JsonNode paged =
                data(
                        perform(
                                        get("/api/admin/sys-users")
                                                .param("keyword", tag)
                                                .param("page", "2")
                                                .param("pageSize", "1"),
                                        superAdmin)
                                .andExpect(status().isOk()));
        assertThat(paged.get("total").asLong()).isEqualTo(2);
        assertThat(paged.get("items"))
                .extracting(item -> item.get("userId").asLong())
                .containsExactly(zhou);

        // LIKE 通配符按字面匹配
        JsonNode wildcard =
                data(
                        perform(get("/api/admin/sys-users").param("keyword", tag + "%"), superAdmin)
                                .andExpect(status().isOk()));
        assertThat(wildcard.get("total").asLong()).isZero();

        String selfName = "自己" + tag;
        jdbcTemplate.update(
                "UPDATE sys_user SET real_name = ? WHERE id = ?", selfName, superAdminId);
        JsonNode self =
                data(
                        perform(get("/api/admin/sys-users").param("keyword", selfName), superAdmin)
                                .andExpect(status().isOk()));
        assertThat(self.at("/items/0/self").asBoolean()).isTrue();

        perform(get("/api/admin/sys-users").param("status", "LOCKED"), superAdmin)
                .andExpect(status().isBadRequest());
    }

    @Test
    void detailAndRoleOptions() throws Exception {
        String tag = uniqueTag();
        long userId = createViaApi(tag + "u", "张婷", "ENABLED", roleId("QUESTION_EDITOR"));

        perform(get("/api/admin/sys-users/" + userId), superAdmin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value(tag + "u"))
                .andExpect(jsonPath("$.data.realName").value("张婷"))
                .andExpect(jsonPath("$.data.roleIds[0]").value(roleId("QUESTION_EDITOR")))
                .andExpect(jsonPath("$.data.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        perform(get("/api/admin/sys-users/99999999"), superAdmin)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // 只有 sys_user:view、没有 role:view 也能取到可选角色
        String viewer =
                adminAccounts.newUserWithRole(
                        "只读", adminAccounts.createRole(uniqueName(), "sys_user:view"));
        JsonNode options =
                data(
                        perform(get("/api/admin/sys-users/role-options"), viewer)
                                .andExpect(status().isOk()));
        assertThat(options.get(0).get("code").asText()).isEqualTo("SUPER_ADMIN");
        assertThat(options.get(0).has("description")).isTrue();
        perform(get("/api/admin/roles"), viewer).andExpect(status().isForbidden());
    }

    // ---------- 新增 ----------

    @Test
    void createWithMultipleRolesGrantsUnionAndLogs() throws Exception {
        String username = uniqueTag() + "new";
        long dashboardRole = adminAccounts.createRole(uniqueName(), "dashboard:view");
        long courseRole = adminAccounts.createRole(uniqueName(), "course:view", "course:update");

        long userId = createViaApi(username, "陈浩", "ENABLED", dashboardRole, courseRole);

        String hash =
                jdbcTemplate.queryForObject(
                        "SELECT password_hash FROM sys_user WHERE id = ?", String.class, userId);
        assertThat(hash).startsWith("$2").doesNotContain(PASSWORD);
        JsonNode user = data(login(username, PASSWORD).andExpect(status().isOk())).get("user");
        assertThat(user.get("permissions"))
                .extracting(JsonNode::asText)
                .containsExactlyInAnyOrder("dashboard:view", "course:view", "course:update");

        assertThat(logsOf(userId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("module")).isEqualTo("sys_user");
                    assertThat(log.get("operation_type")).isEqualTo("CREATE");
                    assertThat(log.get("target_desc")).isEqualTo("陈浩");
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                    assertThat(String.valueOf(log.get("detail"))).doesNotContain(PASSWORD);
                });
    }

    @Test
    void createValidatesInputAndUsernameUniqueness() throws Exception {
        String username = uniqueTag() + "dup";
        createViaApi(username, "甲", "ENABLED", roleId("CONTENT_OPERATOR"));

        for (String bad : List.of("abc", "a".repeat(33), "has-dash", "中文账号号")) {
            perform(
                            post("/api/admin/sys-users"),
                            superAdmin,
                            createBody(bad, "乙", PASSWORD, "ENABLED", roleId("CONTENT_OPERATOR")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("username"));
        }
        for (String bad : List.of("short1", "onlyletters", "1234567890", "a1" + "x".repeat(63))) {
            perform(
                            post("/api/admin/sys-users"),
                            superAdmin,
                            createBody(
                                    uniqueTag() + "p",
                                    "乙",
                                    bad,
                                    "ENABLED",
                                    roleId("CONTENT_OPERATOR")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("password"));
        }
        perform(
                        post("/api/admin/sys-users"),
                        superAdmin,
                        createBody(uniqueTag() + "r", "乙", PASSWORD, "ENABLED"))
                .andExpect(status().isBadRequest());
        perform(
                        post("/api/admin/sys-users"),
                        superAdmin,
                        createBody(uniqueTag() + "r", "乙", PASSWORD, "ENABLED", 99999999L))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("角色不存在"));

        perform(
                        post("/api/admin/sys-users"),
                        superAdmin,
                        createBody(username, "丙", PASSWORD, "ENABLED", roleId("CONTENT_OPERATOR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYS_USER_USERNAME_DUPLICATED"));
    }

    // ---------- 编辑 ----------

    @Test
    void updateChangesUsernameAndRefreshesSessionPermissions() throws Exception {
        String tag = uniqueTag();
        long dashboardRole = adminAccounts.createRole("看板" + tag, "dashboard:view");
        long courseRole = adminAccounts.createRole("课程" + tag, "course:view");
        long userId = createViaApi(tag + "old", "刘洋", "ENABLED", dashboardRole);
        String bearer = "Bearer " + data(login(tag + "old", PASSWORD)).get("token").asText();
        assertThat(sessionPermissions(bearer)).containsExactly("dashboard:view");

        perform(
                        put("/api/admin/sys-users/" + userId),
                        superAdmin,
                        updateBody(tag + "new", "刘洋洋", dashboardRole, courseRole))
                .andExpect(status().isOk());

        // 旧令牌仍有效（改账号不影响已登录会话），权限已刷新为两个角色的并集
        assertThat(sessionPermissions(bearer))
                .containsExactlyInAnyOrder("dashboard:view", "course:view");
        login(tag + "new", PASSWORD).andExpect(status().isOk());
        assertThat(lastLog(userId).get("target_desc"))
                .isEqualTo("刘洋洋（角色改为：看板" + tag + "、课程" + tag + "）");

        // 只改姓名：日志只记姓名
        perform(
                        put("/api/admin/sys-users/" + userId),
                        superAdmin,
                        updateBody(tag + "new", "刘洋", dashboardRole, courseRole))
                .andExpect(status().isOk());
        assertThat(lastLog(userId).get("operation_type")).isEqualTo("UPDATE");
        assertThat(lastLog(userId).get("target_desc")).isEqualTo("刘洋");

        long other = createViaApi(tag + "other", "其他", "ENABLED", dashboardRole);
        perform(
                        put("/api/admin/sys-users/" + other),
                        superAdmin,
                        updateBody(tag + "new", "其他", dashboardRole))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYS_USER_USERNAME_DUPLICATED"));
        perform(
                        put("/api/admin/sys-users/99999999"),
                        superAdmin,
                        updateBody(tag + "x", "无", dashboardRole))
                .andExpect(status().isNotFound());
    }

    // ---------- 启停 ----------

    @Test
    void disableRevokesTokensImmediatelyAndEnableAllowsLoginAgain() throws Exception {
        String username = uniqueTag() + "dis";
        long userId = createViaApi(username, "张婷", "ENABLED", roleId("CONTENT_OPERATOR"));
        String first = "Bearer " + data(login(username, PASSWORD)).get("token").asText();
        String second = "Bearer " + data(login(username, PASSWORD)).get("token").asText();
        perform(get("/api/admin/auth/me"), first).andExpect(status().isOk());

        perform(
                        patch("/api/admin/sys-users/" + userId + "/status"),
                        superAdmin,
                        Map.of("status", "DISABLED"))
                .andExpect(status().isOk());

        perform(get("/api/admin/auth/me"), first).andExpect(status().isUnauthorized());
        perform(get("/api/admin/auth/me"), second).andExpect(status().isUnauthorized());
        login(username, PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_ACCOUNT_DISABLED"));
        assertThat(lastLog(userId).get("operation_type")).isEqualTo("DISABLE");

        perform(
                        patch("/api/admin/sys-users/" + userId + "/status"),
                        superAdmin,
                        Map.of("status", "ENABLED"))
                .andExpect(status().isOk());
        login(username, PASSWORD).andExpect(status().isOk());
        assertThat(lastLog(userId).get("operation_type")).isEqualTo("ENABLE");
        assertThat(lastLog(userId).get("target_desc")).isEqualTo("张婷");

        perform(
                        patch("/api/admin/sys-users/" + userId + "/status"),
                        superAdmin,
                        Map.of("status", "LOCKED"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cannotDisableOrDeleteSelf() throws Exception {
        perform(
                        patch("/api/admin/sys-users/" + superAdminId + "/status"),
                        superAdmin,
                        Map.of("status", "DISABLED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYS_USER_SELF_OPERATION"));
        perform(delete("/api/admin/sys-users/" + superAdminId), superAdmin)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYS_USER_SELF_OPERATION"));
        perform(get("/api/admin/auth/me"), superAdmin).andExpect(status().isOk());
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT status FROM sys_user WHERE id = ?",
                                String.class,
                                superAdminId))
                .isEqualTo("ENABLED");
        // 失败也记日志
        assertThat(lastLog(superAdminId))
                .containsEntry("result", "FAILURE")
                .containsEntry("result_message", "不能停用或删除自己");
    }

    // ---------- 重置密码 ----------

    @Test
    void resetPasswordReplacesPasswordRevokesTokensAndLogs() throws Exception {
        String username = uniqueTag() + "pwd";
        long userId = createViaApi(username, "陈浩", "ENABLED", roleId("STUDENT_OPERATOR"));
        String bearer = "Bearer " + data(login(username, PASSWORD)).get("token").asText();
        String newPassword = "NewPass456";

        perform(
                        put("/api/admin/sys-users/" + userId + "/password"),
                        superAdmin,
                        Map.of("newPassword", newPassword))
                .andExpect(status().isOk());

        perform(get("/api/admin/auth/me"), bearer).andExpect(status().isUnauthorized());
        login(username, PASSWORD).andExpect(status().isUnauthorized());
        login(username, newPassword).andExpect(status().isOk());
        Map<String, Object> log = lastLog(userId);
        assertThat(log.get("operation_type")).isEqualTo("RESET_PASSWORD");
        assertThat(log.get("target_desc")).isEqualTo("陈浩");
        assertThat(log.values())
                .allSatisfy(value -> assertThat(String.valueOf(value)).doesNotContain(newPassword));

        perform(
                        put("/api/admin/sys-users/" + userId + "/password"),
                        superAdmin,
                        Map.of("newPassword", "weakpass"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"));
    }

    // ---------- 删除 ----------

    @Test
    void onlyDisabledUsersCanBeDeleted() throws Exception {
        String username = uniqueTag() + "del";
        long userId = createViaApi(username, "周静", "ENABLED", roleId("CONTENT_OPERATOR"));

        perform(delete("/api/admin/sys-users/" + userId), superAdmin)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYS_USER_NOT_DISABLED"));
        assertThat(lastLog(userId))
                .containsEntry("operation_type", "DELETE")
                .containsEntry("result", "FAILURE")
                .containsEntry("result_message", "只有已停用的用户可删除");

        perform(
                        patch("/api/admin/sys-users/" + userId + "/status"),
                        superAdmin,
                        Map.of("status", "DISABLED"))
                .andExpect(status().isOk());
        perform(delete("/api/admin/sys-users/" + userId), superAdmin).andExpect(status().isOk());

        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM sys_user WHERE id = ?",
                                Integer.class,
                                userId))
                .isZero();
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM sys_user_role WHERE user_id = ?",
                                Integer.class,
                                userId))
                .isZero();
        assertThat(lastLog(userId))
                .containsEntry("operation_type", "DELETE")
                .containsEntry("target_desc", "周静");
        perform(delete("/api/admin/sys-users/" + userId), superAdmin)
                .andExpect(status().isNotFound());
        login(username, PASSWORD).andExpect(status().isUnauthorized());
    }

    // ---------- 超级管理员保护 ----------

    @Test
    void onlySuperAdminCanGrantOrRevokeSuperAdminRoleOrOperateSuperAdmins() throws Exception {
        String tag = uniqueTag();
        String manager =
                adminAccounts.newUserWithRole(
                        "经理", adminAccounts.createRole(uniqueName(), ALL_SYS_USER_PERMISSIONS));
        long contentRole = roleId("CONTENT_OPERATOR");
        long normal = createViaApi(tag + "n", "普通", "ENABLED", contentRole);
        long otherSuper = createViaApi(tag + "s", "另一位超管", "ENABLED", superAdminRoleId);
        long disabledSuper = createViaApi(tag + "ds", "停用的超管", "DISABLED", superAdminRoleId);

        // 非超级管理员：授予、取消、操作超级管理员一律 403 SUPER_ADMIN_REQUIRED
        expectSuperAdminRequired(
                perform(
                        post("/api/admin/sys-users"),
                        manager,
                        createBody(tag + "x", "新超管", PASSWORD, "ENABLED", superAdminRoleId)));
        expectSuperAdminRequired(
                perform(
                        put("/api/admin/sys-users/" + normal),
                        manager,
                        updateBody(tag + "n", "普通", contentRole, superAdminRoleId)));
        expectSuperAdminRequired(
                perform(
                        put("/api/admin/sys-users/" + otherSuper),
                        manager,
                        updateBody(tag + "s", "另一位超管", contentRole)));
        expectSuperAdminRequired(
                perform(
                        put("/api/admin/sys-users/" + otherSuper),
                        manager,
                        updateBody(tag + "s", "改名", superAdminRoleId)));
        expectSuperAdminRequired(
                perform(
                        patch("/api/admin/sys-users/" + otherSuper + "/status"),
                        manager,
                        Map.of("status", "DISABLED")));
        expectSuperAdminRequired(
                perform(
                        patch("/api/admin/sys-users/" + disabledSuper + "/status"),
                        manager,
                        Map.of("status", "ENABLED")));
        expectSuperAdminRequired(
                perform(
                        put("/api/admin/sys-users/" + otherSuper + "/password"),
                        manager,
                        Map.of("newPassword", "NewPass456")));
        expectSuperAdminRequired(perform(delete("/api/admin/sys-users/" + disabledSuper), manager));
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM sys_user WHERE username = ?",
                                Integer.class,
                                tag + "x"))
                .isZero();
        assertThat(roleIdsOf(normal)).containsExactly(contentRole);
        // 业务规则拒绝的 403 记为失败日志，便于审计越权尝试（API 设计 2.10）
        assertThat(lastLog(otherSuper))
                .containsEntry("operation_type", "RESET_PASSWORD")
                .containsEntry("result", "FAILURE")
                .containsEntry("result_message", "需要超级管理员才能执行");
        assertThat(logsOf(otherSuper))
                .filteredOn(log -> "FAILURE".equals(log.get("result")))
                .extracting(log -> log.get("operation_type"))
                .containsExactly("UPDATE", "UPDATE", "DISABLE", "RESET_PASSWORD");

        // 非超级管理员可以正常管理普通用户
        perform(
                        put("/api/admin/sys-users/" + normal),
                        manager,
                        updateBody(tag + "n", "普通2", contentRole))
                .andExpect(status().isOk());

        // 超级管理员可以授予、取消、操作其他超级管理员
        perform(
                        put("/api/admin/sys-users/" + normal),
                        superAdmin,
                        updateBody(tag + "n", "普通", contentRole, superAdminRoleId))
                .andExpect(status().isOk());
        perform(
                        put("/api/admin/sys-users/" + otherSuper),
                        superAdmin,
                        updateBody(tag + "s", "另一位超管", contentRole))
                .andExpect(status().isOk());
        perform(
                        put("/api/admin/sys-users/" + disabledSuper + "/password"),
                        superAdmin,
                        Map.of("newPassword", "NewPass456"))
                .andExpect(status().isOk());
        perform(delete("/api/admin/sys-users/" + disabledSuper), superAdmin)
                .andExpect(status().isOk());
        perform(
                        patch("/api/admin/sys-users/" + normal + "/status"),
                        superAdmin,
                        Map.of("status", "DISABLED"))
                .andExpect(status().isOk());
    }

    @Test
    void atLeastOneEnabledSuperAdminMustRemain() throws Exception {
        // 共享数据库中还有其他用例和初始化建的超级管理员：先临时停用，用例结束后恢复
        List<Long> others =
                jdbcTemplate.queryForList(
                        "SELECT u.id FROM sys_user u JOIN sys_user_role ur ON ur.user_id = u.id"
                                + " JOIN sys_role r ON r.id = ur.role_id"
                                + " WHERE r.code = 'SUPER_ADMIN' AND u.status = 'ENABLED' AND u.id <> ?",
                        Long.class,
                        superAdminId);
        jdbcTemplate.update(
                "UPDATE sys_user SET status = 'DISABLED' WHERE id = ANY (?)",
                (Object) others.toArray(Long[]::new));
        try {
            String tag = uniqueTag();
            long contentRole = roleId("CONTENT_OPERATOR");
            String username =
                    jdbcTemplate.queryForObject(
                            "SELECT username FROM sys_user WHERE id = ?",
                            String.class,
                            superAdminId);

            // 唯一启用的超级管理员不能取消自己的超级管理员角色
            perform(
                            put("/api/admin/sys-users/" + superAdminId),
                            superAdmin,
                            updateBody(username, "王敏", contentRole))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SUPER_ADMIN_LAST_ONE"));
            assertThat(roleIdsOf(superAdminId)).containsExactly(superAdminRoleId);
            assertThat(lastLog(superAdminId))
                    .containsEntry("operation_type", "UPDATE")
                    .containsEntry("result", "FAILURE")
                    .containsEntry("result_message", "至少保留一个启用的超级管理员");

            // 已停用的超级管理员不计入：取消其角色不受影响
            long disabledSuper = createViaApi(tag + "ds", "停用超管", "DISABLED", superAdminRoleId);
            perform(
                            put("/api/admin/sys-users/" + disabledSuper),
                            superAdmin,
                            updateBody(tag + "ds", "停用超管", contentRole))
                    .andExpect(status().isOk());

            // 另有一位启用的超级管理员后，可以取消自己的超级管理员角色
            createViaApi(tag + "s2", "第二位超管", "ENABLED", superAdminRoleId);
            perform(
                            put("/api/admin/sys-users/" + superAdminId),
                            superAdmin,
                            updateBody(username, "王敏", contentRole))
                    .andExpect(status().isOk());
            // 会话已刷新：不再是超级管理员
            perform(get("/api/admin/auth/me"), superAdmin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.superAdmin").value(false));
        } finally {
            jdbcTemplate.update(
                    "UPDATE sys_user SET status = 'ENABLED' WHERE id = ANY (?)",
                    (Object) others.toArray(Long[]::new));
        }
    }

    @Test
    void lastEnabledSuperAdminCannotBeDisabledEvenWithStaleSession() throws Exception {
        // 操作人会话仍标记为超级管理员，但其角色已在库中被取消（会话尚未刷新），目标是库中唯一启用的超级管理员
        List<Long> others =
                jdbcTemplate.queryForList(
                        "SELECT u.id FROM sys_user u JOIN sys_user_role ur ON ur.user_id = u.id"
                                + " JOIN sys_role r ON r.id = ur.role_id"
                                + " WHERE r.code = 'SUPER_ADMIN' AND u.status = 'ENABLED' AND u.id <> ?",
                        Long.class,
                        superAdminId);
        jdbcTemplate.update(
                "UPDATE sys_user SET status = 'DISABLED' WHERE id = ANY (?)",
                (Object) others.toArray(Long[]::new));
        try {
            long target = createViaApi(uniqueTag() + "t", "最后的超管", "ENABLED", superAdminRoleId);
            jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", superAdminId);

            perform(
                            patch("/api/admin/sys-users/" + target + "/status"),
                            superAdmin,
                            Map.of("status", "DISABLED"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SUPER_ADMIN_LAST_ONE"));
            assertThat(
                            jdbcTemplate.queryForObject(
                                    "SELECT status FROM sys_user WHERE id = ?",
                                    String.class,
                                    target))
                    .isEqualTo("ENABLED");
        } finally {
            jdbcTemplate.update(
                    "UPDATE sys_user SET status = 'ENABLED' WHERE id = ANY (?)",
                    (Object) others.toArray(Long[]::new));
        }
    }

    // ---------- 权限 ----------

    @Test
    void everyEndpointRequiresItsPermissionAndForbiddenIsNotLogged() throws Exception {
        long target = createViaApi(uniqueTag() + "t", "目标", "DISABLED", roleId("CONTENT_OPERATOR"));
        String viewer =
                adminAccounts.newUserWithRole(
                        "只读", adminAccounts.createRole(uniqueName(), "sys_user:view"));
        String nobody =
                adminAccounts.newUserWithRole(
                        "无权", adminAccounts.createRole(uniqueName(), "role:view"));
        long before = sysUserLogCount();

        for (String path :
                List.of(
                        "/api/admin/sys-users",
                        "/api/admin/sys-users/" + target,
                        "/api/admin/sys-users/role-options")) {
            perform(get(path), nobody)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            perform(get(path), viewer).andExpect(status().isOk());
            perform(get(path), null).andExpect(status().isUnauthorized());
        }
        Map<String, Object> create =
                createBody(uniqueTag() + "c", "新", PASSWORD, "ENABLED", roleId("CONTENT_OPERATOR"));
        perform(post("/api/admin/sys-users"), viewer, create).andExpect(status().isForbidden());
        perform(
                        put("/api/admin/sys-users/" + target),
                        viewer,
                        updateBody(uniqueTag(), "新", roleId("CONTENT_OPERATOR")))
                .andExpect(status().isForbidden());
        perform(
                        patch("/api/admin/sys-users/" + target + "/status"),
                        viewer,
                        Map.of("status", "ENABLED"))
                .andExpect(status().isForbidden());
        perform(
                        put("/api/admin/sys-users/" + target + "/password"),
                        viewer,
                        Map.of("newPassword", "NewPass456"))
                .andExpect(status().isForbidden());
        perform(delete("/api/admin/sys-users/" + target), viewer).andExpect(status().isForbidden());
        perform(delete("/api/admin/sys-users/" + target), null)
                .andExpect(status().isUnauthorized());

        // 每个写接口各自需要对应的权限点
        String toggler =
                adminAccounts.newUserWithRole(
                        "启停",
                        adminAccounts.createRole(uniqueName(), "sys_user:view", "sys_user:toggle"));
        perform(delete("/api/admin/sys-users/" + target), toggler)
                .andExpect(status().isForbidden());
        perform(
                        put("/api/admin/sys-users/" + target + "/password"),
                        toggler,
                        Map.of("newPassword", "NewPass456"))
                .andExpect(status().isForbidden());

        assertThat(sysUserLogCount()).isEqualTo(before);
    }

    // ---------- 辅助 ----------

    private void expectSuperAdminRequired(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPER_ADMIN_REQUIRED"));
    }

    private long createViaApi(String username, String realName, String status, Long... roleIds)
            throws Exception {
        return data(perform(
                                post("/api/admin/sys-users"),
                                superAdmin,
                                createBody(username, realName, PASSWORD, status, roleIds))
                        .andExpect(status().isCreated()))
                .get("userId")
                .asLong();
    }

    private static Map<String, Object> createBody(
            String username, String realName, String password, String status, Long... roleIds) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("realName", realName);
        body.put("password", password);
        body.put("status", status);
        body.put("roleIds", List.of(roleIds));
        return body;
    }

    private static Map<String, Object> updateBody(
            String username, String realName, Long... roleIds) {
        return Map.of("username", username, "realName", realName, "roleIds", List.of(roleIds));
    }

    private ResultActions login(String username, String password) throws Exception {
        return perform(
                post("/api/admin/auth/login"),
                null,
                Map.of("username", username, "password", password));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String bearer)
            throws Exception {
        return perform(request, bearer, null);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String bearer, Object body)
            throws Exception {
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(request);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return objectMapper
                .readTree(result.andReturn().getResponse().getContentAsString())
                .get("data");
    }

    private Long roleId(String code) {
        return adminAccounts.presetRoleId(code);
    }

    private List<Long> roleIdsOf(long userId) {
        return jdbcTemplate.queryForList(
                "SELECT role_id FROM sys_user_role WHERE user_id = ? ORDER BY role_id",
                Long.class,
                userId);
    }

    private List<String> sessionPermissions(String bearer) throws Exception {
        JsonNode me = data(perform(get("/api/admin/auth/me"), bearer).andExpect(status().isOk()));
        return objectMapper.convertValue(
                me.get("permissions"),
                objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
    }

    /** 管理操作日志（不含登录日志）。 */
    private List<Map<String, Object>> logsOf(long userId) {
        return jdbcTemplate.queryForList(
                "SELECT module, operation_type, target_desc, result, result_message, detail::text AS detail"
                        + " FROM sys_operation_log WHERE target_type = 'SYS_USER' AND target_id = ?"
                        + " AND operation_type <> 'LOGIN' ORDER BY id",
                userId);
    }

    private Map<String, Object> lastLog(long userId) {
        List<Map<String, Object>> logs = logsOf(userId);
        return logs.get(logs.size() - 1);
    }

    private long sysUserLogCount() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM sys_operation_log WHERE module = 'sys_user' AND operation_type <> 'LOGIN'",
                Long.class);
    }

    private static String uniqueTag() {
        return "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String uniqueName() {
        return "角色-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

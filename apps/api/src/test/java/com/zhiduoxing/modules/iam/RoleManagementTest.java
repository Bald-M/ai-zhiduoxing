package com.zhiduoxing.modules.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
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

/** 角色管理（ADM-74–80）：规则、权限点校验、操作日志与会话刷新。 */
@IntegrationTest
class RoleManagementTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private ObjectMapper objectMapper;

    private String superAdmin;

    @BeforeEach
    void setUp() {
        superAdmin = adminAccounts.newUserWithRole("王敏", adminAccounts.presetRoleId("SUPER_ADMIN"));
    }

    @Test
    void listShowsPresetRolesFirstWithUserCount() throws Exception {
        String name = uniqueName();
        long roleId = adminAccounts.createRole(name, "dashboard:view");
        adminAccounts.assignRole(adminAccounts.createUser("甲"), roleId);
        adminAccounts.assignRole(adminAccounts.createUser("乙"), roleId);

        JsonNode roles =
                data(perform(get("/api/admin/roles"), superAdmin).andExpect(status().isOk()));

        assertThat(roles.get(0).get("code").asText()).isEqualTo("SUPER_ADMIN");
        assertThat(roles.get(0).get("isPreset").asBoolean()).isTrue();
        JsonNode custom = find(roles, "roleId", roleId);
        assertThat(custom.get("name").asText()).isEqualTo(name);
        assertThat(custom.get("isPreset").asBoolean()).isFalse();
        assertThat(custom.get("code").isNull()).isTrue();
        assertThat(custom.get("userCount").asInt()).isEqualTo(2);
    }

    @Test
    void detailReturnsPermissionsAndUsers() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "course:view", "course:update");
        long userId = adminAccounts.createUser("刘洋");
        adminAccounts.assignRole(userId, roleId);

        JsonNode detail =
                data(
                        perform(get("/api/admin/roles/" + roleId), superAdmin)
                                .andExpect(status().isOk()));

        assertThat(detail.get("permissionIds"))
                .extracting(JsonNode::asLong)
                .containsExactlyInAnyOrderElementsOf(permissionIds("course:view", "course:update"));
        assertThat(detail.get("users")).hasSize(1);
        assertThat(detail.at("/users/0/userId").asLong()).isEqualTo(userId);
        assertThat(detail.at("/users/0/realName").asText()).isEqualTo("刘洋");
        perform(get("/api/admin/roles/99999999"), superAdmin)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void superAdminRoleDetailListsAllPermissions() throws Exception {
        long superRoleId = adminAccounts.presetRoleId("SUPER_ADMIN");
        int total =
                jdbcTemplate.queryForObject("SELECT count(*) FROM sys_permission", Integer.class);

        perform(get("/api/admin/roles/" + superRoleId), superAdmin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.permissionIds.length()").value(total));
    }

    @Test
    void permissionMatrixGroupsActionsByMenuInOrder() throws Exception {
        JsonNode menus =
                data(perform(get("/api/admin/permissions"), superAdmin).andExpect(status().isOk()));

        assertThat(menus)
                .extracting(menu -> menu.get("menuCode").asText())
                .containsExactly(
                        "dashboard",
                        "subject",
                        "course",
                        "practice_question",
                        "interview_question",
                        "route",
                        "student",
                        "sys_user",
                        "role",
                        "operation_log",
                        "sys_param");
        assertThat(menus.get(0).get("menuName").asText()).isEqualTo("数据看板");
        assertThat(find(menus, "menuCode", "role").get("actions"))
                .extracting(action -> action.get("action").asText())
                .containsExactly("VIEW", "CREATE", "UPDATE", "DELETE");
        assertThat(find(menus, "menuCode", "student").get("actions"))
                .extracting(action -> action.get("code").asText())
                .containsExactly("student:view", "student:toggle");
    }

    @Test
    void createAddsCustomRoleWithAutoViewAndLogs() throws Exception {
        String name = uniqueName();

        JsonNode created =
                data(
                        perform(
                                        post("/api/admin/roles"),
                                        superAdmin,
                                        Map.of(
                                                "name",
                                                "  " + name + "  ",
                                                "description",
                                                "只看数据",
                                                "permissionIds",
                                                permissionIds("course:update")))
                                .andExpect(status().isCreated()));
        long roleId = created.get("roleId").asLong();

        Map<String, Object> row =
                jdbcTemplate.queryForMap(
                        "SELECT name, description, code, is_preset FROM sys_role WHERE id = ?",
                        roleId);
        assertThat(row)
                .containsEntry("name", name)
                .containsEntry("description", "只看数据")
                .containsEntry("is_preset", false);
        assertThat(row.get("code")).isNull();
        assertThat(grantedCodes(roleId)).containsExactlyInAnyOrder("course:view", "course:update");
        assertThat(logsOf(roleId))
                .singleElement()
                .satisfies(log ->
                        assertThat(log)
                                .containsEntry("module", "role")
                                .containsEntry("operation_type", "CREATE")
                                .containsEntry("target_type", "ROLE")
                                .containsEntry("target_desc", name)
                                .containsEntry("result", "SUCCESS"));
    }

    @Test
    void duplicateNameIsRejectedAndFailureIsLogged() throws Exception {
        String name = uniqueName();
        long existingId = adminAccounts.createRole(name);

        perform(
                        post("/api/admin/roles"),
                        superAdmin,
                        Map.of("name", name, "permissionIds", List.of()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_NAME_DUPLICATED"));
        long otherId = adminAccounts.createRole(uniqueName());
        perform(put("/api/admin/roles/" + otherId), superAdmin, Map.of("name", name))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_NAME_DUPLICATED"));
        // 改成自己当前的名字不算重名
        perform(
                        put("/api/admin/roles/" + existingId),
                        superAdmin,
                        Map.of("name", name, "description", "新说明"))
                .andExpect(status().isOk());

        assertThat(
                        jdbcTemplate.queryForList(
                                "SELECT operation_type, result, result_message FROM sys_operation_log"
                                        + " WHERE module = 'role' AND target_desc = ? ORDER BY id",
                                name))
                .extracting(log ->
                        log.get("operation_type")
                                + "/"
                                + log.get("result")
                                + "/"
                                + log.get("result_message"))
                .containsExactly(
                        "CREATE/FAILURE/角色名已存在", "UPDATE/FAILURE/角色名已存在", "UPDATE/SUCCESS/null");
    }

    @Test
    void presetRoleCanBeRenamed() throws Exception {
        long presetId = adminAccounts.createRole(uniqueName());
        jdbcTemplate.update(
                "UPDATE sys_role SET code = ?, is_preset = true WHERE id = ?",
                "TEST_" + presetId,
                presetId);
        String newName = uniqueName();

        perform(
                        put("/api/admin/roles/" + presetId),
                        superAdmin,
                        Map.of("name", newName, "description", ""))
                .andExpect(status().isOk());

        Map<String, Object> row =
                jdbcTemplate.queryForMap(
                        "SELECT name, description, code FROM sys_role WHERE id = ?", presetId);
        assertThat(row).containsEntry("name", newName).containsEntry("code", "TEST_" + presetId);
        assertThat(row.get("description")).isNull();
    }

    @Test
    void presetRoleCannotBeDeleted() throws Exception {
        long presetId = adminAccounts.presetRoleId("QUESTION_EDITOR");

        perform(delete("/api/admin/roles/" + presetId), superAdmin)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_PRESET_UNDELETABLE"));

        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM sys_role WHERE id = ?",
                                Integer.class,
                                presetId))
                .isOne();
        assertThat(logsOf(presetId))
                .last()
                .satisfies(log ->
                        assertThat(log)
                                .containsEntry("operation_type", "DELETE")
                                .containsEntry("result", "FAILURE")
                                .containsEntry("result_message", "预置角色不能删除")
                                .containsEntry("target_desc", "题库编辑"));
    }

    @Test
    void customRoleInUseCannotBeDeletedEvenIfUserIsDisabled() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "course:view");
        long userId = adminAccounts.createUser("停用用户");
        jdbcTemplate.update("UPDATE sys_user SET status = 'DISABLED' WHERE id = ?", userId);
        adminAccounts.assignRole(userId, roleId);

        perform(delete("/api/admin/roles/" + roleId), superAdmin)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_IN_USE"))
                .andExpect(jsonPath("$.message").value("该角色有 1 位用户在使用，请先解除分配"));
        assertThat(grantedCodes(roleId)).containsExactly("course:view");
    }

    @Test
    void unusedCustomRoleIsDeletedWithItsPermissions() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "course:view", "course:update");

        perform(delete("/api/admin/roles/" + roleId), superAdmin).andExpect(status().isOk());

        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM sys_role WHERE id = ?",
                                Integer.class,
                                roleId))
                .isZero();
        assertThat(grantedCodes(roleId)).isEmpty();
        assertThat(logsOf(roleId)).extracting(log -> log.get("result")).containsExactly("SUCCESS");
        perform(delete("/api/admin/roles/" + roleId), superAdmin).andExpect(status().isNotFound());
    }

    @Test
    void updatePermissionsAddsViewLogsDiffAndRefreshesSessions() throws Exception {
        long roleId =
                adminAccounts.createRole(
                        uniqueName(), "course:view", "course:update", "subject:view");
        long userId = adminAccounts.createUser("张婷");
        adminAccounts.assignRole(userId, roleId);
        String userBearer = adminAccounts.bearerOf(userId);

        perform(
                        put("/api/admin/roles/" + roleId + "/permissions"),
                        superAdmin,
                        Map.of(
                                "permissionIds",
                                permissionIds("course:view", "practice_question:import")))
                .andExpect(status().isOk());

        assertThat(grantedCodes(roleId))
                .containsExactlyInAnyOrder(
                        "course:view", "practice_question:view", "practice_question:import");
        JsonNode detail =
                objectMapper.readTree(
                        jdbcTemplate.queryForObject(
                                "SELECT detail::text FROM sys_operation_log WHERE target_type = 'ROLE' AND target_id = ?"
                                        + " AND operation_type = 'UPDATE' ORDER BY id DESC LIMIT 1",
                                String.class,
                                roleId));
        assertThat(detail.get("added"))
                .extracting(JsonNode::asText)
                .containsExactly("practice_question:view", "practice_question:import");
        assertThat(detail.get("removed"))
                .extracting(JsonNode::asText)
                .containsExactly("subject:view", "course:update");
        // 已登录用户的会话立即生效
        assertThat(sessionPermissions(userBearer))
                .containsExactly(
                        "course:view", "practice_question:view", "practice_question:import");
    }

    @Test
    void permissionsCanBeClearedAndUnknownIdsAreRejected() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "course:view");

        perform(
                        put("/api/admin/roles/" + roleId + "/permissions"),
                        superAdmin,
                        Map.of("permissionIds", List.of()))
                .andExpect(status().isOk());
        assertThat(grantedCodes(roleId)).isEmpty();

        perform(
                        put("/api/admin/roles/" + roleId + "/permissions"),
                        superAdmin,
                        Map.of("permissionIds", List.of(99999999)))
                .andExpect(status().isBadRequest());
        Long viewId = permissionIds("course:view").get(0);
        perform(
                        put("/api/admin/roles/" + roleId + "/permissions"),
                        superAdmin,
                        Map.of("permissionIds", List.of(viewId, viewId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("permissionIds"));
        perform(put("/api/admin/roles/" + roleId + "/permissions"), superAdmin, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("permissionIds"));
    }

    @Test
    void superAdminRolePermissionsAreImmutable() throws Exception {
        long superRoleId = adminAccounts.presetRoleId("SUPER_ADMIN");

        perform(
                        put("/api/admin/roles/" + superRoleId + "/permissions"),
                        superAdmin,
                        Map.of("permissionIds", List.of()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_SUPER_ADMIN_IMMUTABLE"));
    }

    @Test
    void validationErrorsAreRejectedWithoutLogging() throws Exception {
        long before = roleLogCount();

        perform(
                        post("/api/admin/roles"),
                        superAdmin,
                        Map.of("name", " ", "permissionIds", List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(
                        post("/api/admin/roles"),
                        superAdmin,
                        Map.of(
                                "name",
                                "名".repeat(33),
                                "description",
                                "说".repeat(201),
                                "permissionIds",
                                List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));

        assertThat(roleLogCount()).isEqualTo(before);
    }

    @Test
    void everyEndpointRequiresItsPermissionAndForbiddenIsNotLogged() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName());
        String viewer =
                adminAccounts.newUserWithRole(
                        "只读", adminAccounts.createRole(uniqueName(), "role:view"));
        String nobody =
                adminAccounts.newUserWithRole(
                        "无权", adminAccounts.createRole(uniqueName(), "course:view"));
        long before = roleLogCount();

        for (String path :
                List.of(
                        "/api/admin/roles",
                        "/api/admin/roles/" + roleId,
                        "/api/admin/permissions")) {
            perform(get(path), nobody)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            perform(get(path), viewer).andExpect(status().isOk());
            perform(get(path), null).andExpect(status().isUnauthorized());
        }
        Map<String, Object> body = Map.of("name", uniqueName(), "permissionIds", List.of());
        perform(post("/api/admin/roles"), viewer, body).andExpect(status().isForbidden());
        perform(put("/api/admin/roles/" + roleId), viewer, body).andExpect(status().isForbidden());
        perform(put("/api/admin/roles/" + roleId + "/permissions"), viewer, body)
                .andExpect(status().isForbidden());
        perform(delete("/api/admin/roles/" + roleId), viewer).andExpect(status().isForbidden());
        perform(delete("/api/admin/roles/" + roleId), null).andExpect(status().isUnauthorized());

        assertThat(roleLogCount()).isEqualTo(before);
    }

    @Test
    void grantedPermissionsTakeEffectWithoutRelogin() throws Exception {
        long roleId = adminAccounts.createRole(uniqueName(), "role:view");
        long userId = adminAccounts.createUser("赵磊");
        adminAccounts.assignRole(userId, roleId);
        String bearer = adminAccounts.bearerOf(userId);
        Map<String, Object> body = Map.of("name", uniqueName(), "permissionIds", List.of());
        perform(post("/api/admin/roles"), bearer, body).andExpect(status().isForbidden());

        perform(
                        put("/api/admin/roles/" + roleId + "/permissions"),
                        superAdmin,
                        Map.of("permissionIds", permissionIds("role:create")))
                .andExpect(status().isOk());

        perform(post("/api/admin/roles"), bearer, body).andExpect(status().isCreated());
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

    private static JsonNode find(JsonNode array, String field, Object value) {
        for (JsonNode node : array) {
            if (node.get(field).asText().equals(String.valueOf(value))) {
                return node;
            }
        }
        throw new AssertionError("未找到 " + field + "=" + value);
    }

    private List<Long> permissionIds(String... codes) {
        return jdbcTemplate.queryForList(
                "SELECT id FROM sys_permission WHERE code = ANY (?) ORDER BY sort_order",
                Long.class,
                (Object) codes);
    }

    private List<String> grantedCodes(long roleId) {
        return jdbcTemplate.queryForList(
                "SELECT p.code FROM sys_role_permission rp JOIN sys_permission p ON p.id = rp.permission_id"
                        + " WHERE rp.role_id = ? ORDER BY p.sort_order",
                String.class,
                roleId);
    }

    private List<String> sessionPermissions(String bearer) throws Exception {
        JsonNode me = data(perform(get("/api/admin/auth/me"), bearer).andExpect(status().isOk()));
        return objectMapper.convertValue(
                me.get("permissions"),
                objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
    }

    private List<Map<String, Object>> logsOf(long roleId) {
        return jdbcTemplate.queryForList(
                "SELECT module, operation_type, target_type, target_desc, result, result_message"
                        + " FROM sys_operation_log WHERE target_type = 'ROLE' AND target_id = ? ORDER BY id",
                roleId);
    }

    private long roleLogCount() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM sys_operation_log WHERE module = 'role'", Long.class);
    }

    private static String uniqueName() {
        return "角色-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

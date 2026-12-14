package com.zhiduoxing.modules.sysparam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.modules.sysparam.service.SysParamService;
import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 系统参数配置（ADM-83–85）：取值范围、部分保存、操作日志、最近修改、权限与缓存失效。 */
@IntegrationTest
class SysParamTest {

    private static final String CACHE_KEY = "sys_param:all";

    /** 需求第 6 章默认值，按展示顺序。 */
    private static final Map<String, Integer> DEFAULTS = new LinkedHashMap<>();

    static {
        DEFAULTS.put("interview.main_question_count", 5);
        DEFAULTS.put("interview.max_follow_up_rounds", 2);
        DEFAULTS.put("interview.daily_limit", 3);
        DEFAULTS.put("interview.resume_timeout_hours", 24);
        DEFAULTS.put("practice.short_answer_wrong_ratio", 60);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private StringRedisTemplate redis;
    @Autowired private SysParamService sysParamService;

    private long superAdminId;
    private String superAdmin;

    @BeforeEach
    void setUp() {
        resetDefaults();
        superAdminId = adminAccounts.createUser("王敏");
        adminAccounts.assignRole(superAdminId, adminAccounts.presetRoleId("SUPER_ADMIN"));
        superAdmin = adminAccounts.bearerOf(superAdminId);
    }

    @AfterEach
    void tearDown() {
        resetDefaults();
    }

    @Test
    void listReturnsAllParamsInOrderWithRangeAndGroup() throws Exception {
        JsonNode params = data(perform(get("/api/admin/sys-params"), superAdmin, null));

        assertThat(params)
                .extracting(param -> param.get("paramKey").asText())
                .containsExactlyElementsOf(DEFAULTS.keySet());
        assertThat(params)
                .extracting(param -> param.get("paramValue").asInt())
                .containsExactlyElementsOf(DEFAULTS.values());
        JsonNode daily = params.get(2);
        assertThat(daily.get("paramName").asText()).isEqualTo("每日面试次数上限");
        assertThat(daily.get("unit").asText()).isEqualTo("次/天");
        assertThat(daily.get("minValue").asInt()).isEqualTo(1);
        assertThat(daily.get("maxValue").asInt()).isEqualTo(20);
        assertThat(daily.get("description").asText()).isNotBlank();
        assertThat(daily.get("group").asText()).isEqualTo("AI 模拟面试");
        assertThat(params.get(4).get("group").asText()).isEqualTo("刷题");
    }

    /** D9：主问题数 1–10、追问 1–2、每日次数 1–20、续答 1–72、错题比例 1–100。 */
    static Stream<Arguments> ranges() {
        return Stream.of(
                Arguments.of("interview.main_question_count", 1, 10),
                Arguments.of("interview.max_follow_up_rounds", 1, 2),
                Arguments.of("interview.daily_limit", 1, 20),
                Arguments.of("interview.resume_timeout_hours", 1, 72),
                Arguments.of("practice.short_answer_wrong_ratio", 1, 100));
    }

    @ParameterizedTest
    @MethodSource("ranges")
    void boundaryValuesAreAccepted(String paramKey, int min, int max) throws Exception {
        save(superAdmin, item(paramKey, min)).andExpect(status().isOk());
        assertThat(valueOf(paramKey)).isEqualTo(min);

        save(superAdmin, item(paramKey, max)).andExpect(status().isOk());
        assertThat(valueOf(paramKey)).isEqualTo(max);
    }

    @ParameterizedTest
    @MethodSource("ranges")
    void outOfRangeValuesAreRejectedWithFieldError(String paramKey, int min, int max)
            throws Exception {
        for (int value : new int[] {min - 1, max + 1}) {
            save(superAdmin, item(paramKey, value))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("items[0].paramValue"))
                    .andExpect(
                            jsonPath("$.errors[0].message")
                                    .value("取值范围为 %d–%d".formatted(min, max)));
        }
        assertThat(valueOf(paramKey)).isEqualTo(DEFAULTS.get(paramKey));
        assertThat(logCountOf(superAdminId)).isZero();
    }

    @Test
    void invalidItemsAreRejectedAndNothingIsSaved() throws Exception {
        // 一项合法、一项越界：整体不生效，返回所有字段错误
        save(
                        superAdmin,
                        item("interview.daily_limit", 5),
                        item("interview.main_question_count", 11),
                        item("unknown.param", 1),
                        item("interview.daily_limit", 6))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("items[1].paramValue"))
                .andExpect(jsonPath("$.errors[1].field").value("items[2].paramKey"))
                .andExpect(jsonPath("$.errors[1].message").value("参数不存在"))
                .andExpect(jsonPath("$.errors[2].field").value("items[3].paramKey"))
                .andExpect(jsonPath("$.errors[2].message").value("参数重复提交"));
        assertThat(valueOf("interview.daily_limit")).isEqualTo(3);

        // 非整数、缺值、空列表、超过 5 项
        saveRaw(
                        superAdmin,
                        Map.of(
                                "items",
                                List.of(
                                        Map.of(
                                                "paramKey",
                                                "interview.daily_limit",
                                                "paramValue",
                                                3.5))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("items[0].paramValue"))
                .andExpect(jsonPath("$.errors[0].message").value("必须为整数"));
        saveRaw(superAdmin, Map.of("items", List.of(Map.of("paramKey", "interview.daily_limit"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("items[0].paramValue"));
        saveRaw(
                        superAdmin,
                        java.util.Collections.singletonMap(
                                "items", java.util.Collections.singletonList(null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("items[0]"));
        saveRaw(superAdmin, Map.of("items", List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("items"));
        List<Map<String, Object>> sixItems =
                Stream.concat(
                                DEFAULTS.keySet().stream().map(key -> item(key, 1)),
                                Stream.of(item("interview.daily_limit", 2)))
                        .toList();
        saveRaw(superAdmin, Map.of("items", sixItems))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("items"));

        assertThat(DEFAULTS.keySet())
                .allSatisfy(key -> assertThat(valueOf(key)).isEqualTo(DEFAULTS.get(key)));
        assertThat(logCountOf(superAdminId)).isZero();
    }

    @Test
    void partialSaveUpdatesOnlySubmittedItemsAndLogsEachChange() throws Exception {
        save(
                        superAdmin,
                        item("interview.daily_limit", 4),
                        item("interview.resume_timeout_hours", 12),
                        // 值没变：不更新、不记日志
                        item("practice.short_answer_wrong_ratio", 60))
                .andExpect(status().isOk());

        assertThat(valueOf("interview.daily_limit")).isEqualTo(4);
        assertThat(valueOf("interview.resume_timeout_hours")).isEqualTo(12);
        assertThat(valueOf("interview.main_question_count")).isEqualTo(5);
        assertThat(valueOf("interview.max_follow_up_rounds")).isEqualTo(2);
        assertThat(valueOf("practice.short_answer_wrong_ratio")).isEqualTo(60);

        List<Map<String, Object>> logs =
                jdbcTemplate.queryForList(
                        "SELECT module, operation_type, target_type, target_id, target_desc, result,"
                                + " operator_name, detail::text AS detail FROM sys_operation_log"
                                + " WHERE operator_id = ? ORDER BY id",
                        superAdminId);
        assertThat(logs).hasSize(2);
        assertThat(logs)
                .allSatisfy(log -> {
                    assertThat(log.get("module")).isEqualTo("sys_param");
                    assertThat(log.get("operation_type")).isEqualTo("UPDATE");
                    assertThat(log.get("target_type")).isEqualTo("SYS_PARAM");
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                    assertThat(log.get("operator_name")).isEqualTo("王敏");
                });
        assertThat(logs.get(0).get("target_desc")).isEqualTo("每日面试次数上限：3 → 4");
        assertThat(logs.get(0).get("target_id")).isEqualTo(idOf("interview.daily_limit"));
        assertThat(objectMapper.readTree((String) logs.get(0).get("detail")))
                .isEqualTo(
                        objectMapper.readTree(
                                """
                                {"paramKey": "interview.daily_limit", "paramName": "每日面试次数上限",
                                 "before": 3, "after": 4}
                                """));
        assertThat(logs.get(1).get("target_desc")).isEqualTo("面试续答时限：24 → 12");
        assertThat(objectMapper.readTree((String) logs.get(1).get("detail")).get("before").asInt())
                .isEqualTo(24);
    }

    @Test
    void savingUnchangedValuesWritesNoLog() throws Exception {
        save(superAdmin, item("interview.daily_limit", 3)).andExpect(status().isOk());

        assertThat(logCountOf(superAdminId)).isZero();
    }

    @Test
    void recentChangesListsLatestSuccessfulChangesFirst() throws Exception {
        save(superAdmin, item("interview.daily_limit", 4)).andExpect(status().isOk());
        save(superAdmin, item("interview.daily_limit", 5)).andExpect(status().isOk());
        save(superAdmin, item("interview.main_question_count", 8)).andExpect(status().isOk());
        save(superAdmin, item("interview.resume_timeout_hours", 48)).andExpect(status().isOk());
        // 其他模块和失败的日志不出现
        jdbcTemplate.update(
                "INSERT INTO sys_operation_log (operator_id, operator_name, module, operation_type,"
                        + " target_desc, result) VALUES (?, '王敏', 'sys_param', 'UPDATE', '失败记录', 'FAILURE'),"
                        + " (?, '王敏', 'role', 'UPDATE', '角色记录', 'SUCCESS')",
                superAdminId,
                superAdminId);

        JsonNode recent =
                data(perform(get("/api/admin/sys-params/recent-changes"), superAdmin, null));
        assertThat(recent)
                .extracting(change -> change.get("targetDesc").asText())
                .containsExactly("面试续答时限：24 → 48", "面试主问题数：5 → 8", "每日面试次数上限：4 → 5");
        assertThat(recent.get(0).get("operatorName").asText()).isEqualTo("王敏");
        assertThat(recent.get(0).get("createdAt").asText()).isNotBlank();

        JsonNode limited =
                data(
                        perform(
                                get("/api/admin/sys-params/recent-changes?limit=1"),
                                superAdmin,
                                null));
        assertThat(limited).hasSize(1);
        for (String limit : new String[] {"0", "21"}) {
            perform(get("/api/admin/sys-params/recent-changes?limit=" + limit), superAdmin, null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void permissionsAreEnforced() throws Exception {
        String viewer =
                adminAccounts.newUserWithRole(
                        "只读", adminAccounts.createRole(uniqueName(), "sys_param:view"));
        String outsider =
                adminAccounts.newUserWithRole(
                        "无关", adminAccounts.createRole(uniqueName(), "operation_log:view"));

        // 只有查看权限：能看列表和最近修改（不需要日志权限），不能保存
        perform(get("/api/admin/sys-params"), viewer, null).andExpect(status().isOk());
        perform(get("/api/admin/sys-params/recent-changes"), viewer, null)
                .andExpect(status().isOk());
        save(viewer, item("interview.daily_limit", 4))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        perform(get("/api/admin/sys-params"), outsider, null).andExpect(status().isForbidden());
        perform(get("/api/admin/sys-params/recent-changes"), outsider, null)
                .andExpect(status().isForbidden());
        save(outsider, item("interview.daily_limit", 4)).andExpect(status().isForbidden());

        perform(get("/api/admin/sys-params"), null, null).andExpect(status().isUnauthorized());
        assertThat(valueOf("interview.daily_limit")).isEqualTo(3);
    }

    @Test
    void businessReadsSeeNewValueRightAfterSave() throws Exception {
        assertThat(sysParamService.getValue("interview.daily_limit")).isEqualTo(3);
        assertThat(redis.hasKey(CACHE_KEY)).isTrue();

        save(superAdmin, item("interview.daily_limit", 7)).andExpect(status().isOk());

        assertThat(redis.hasKey(CACHE_KEY)).isFalse();
        assertThat(sysParamService.getValue("interview.daily_limit")).isEqualTo(7);
        assertThat(sysParamService.getValue("practice.short_answer_wrong_ratio")).isEqualTo(60);
    }

    @Test
    void failedSaveKeepsCache() throws Exception {
        sysParamService.getValue("interview.daily_limit");

        save(superAdmin, item("interview.daily_limit", 99)).andExpect(status().isBadRequest());

        assertThat(redis.hasKey(CACHE_KEY)).isTrue();
        assertThat(sysParamService.getValue("interview.daily_limit")).isEqualTo(3);
    }

    private void resetDefaults() {
        DEFAULTS.forEach((key, value) ->
                jdbcTemplate.update(
                        "UPDATE sys_param SET param_value = ? WHERE param_key = ?", value, key));
        redis.delete(CACHE_KEY);
    }

    private static Map<String, Object> item(String paramKey, int paramValue) {
        return Map.of("paramKey", paramKey, "paramValue", paramValue);
    }

    @SafeVarargs
    private ResultActions save(String bearer, Map<String, Object>... items) throws Exception {
        return saveRaw(bearer, Map.of("items", List.of(items)));
    }

    private ResultActions saveRaw(String bearer, Object body) throws Exception {
        return perform(patch("/api/admin/sys-params"), bearer, body);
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
                .readTree(
                        result.andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .get("data");
    }

    private int valueOf(String paramKey) {
        return jdbcTemplate.queryForObject(
                "SELECT param_value FROM sys_param WHERE param_key = ?", Integer.class, paramKey);
    }

    private long idOf(String paramKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM sys_param WHERE param_key = ?", Long.class, paramKey);
    }

    private long logCountOf(long operatorId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM sys_operation_log WHERE operator_id = ?",
                Long.class,
                operatorId);
    }

    private static String uniqueName() {
        return "角色-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

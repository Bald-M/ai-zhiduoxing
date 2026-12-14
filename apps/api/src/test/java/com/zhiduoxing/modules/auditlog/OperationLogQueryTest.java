package com.zhiduoxing.modules.auditlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 操作日志查询（ADM-81–82）与日志筛选选项（ADM-88–89）：筛选、分页排序、姓名快照、登录失败、权限、索引。 */
@IntegrationTest
class OperationLogQueryTest {

    private static final String LIST = "/api/admin/operation-logs";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private ObjectMapper objectMapper;

    private String superAdmin;

    /** 用例计数：每个用例分到互不重叠的 2 天过去时间窗口（日志只追加，旧数据会一直留在共享库中）。 */
    private static final AtomicInteger WINDOW_SEQ = new AtomicInteger();

    /** 本用例的时间窗口起点，不受其他用例写入的日志影响。 */
    private OffsetDateTime windowStart;

    @BeforeEach
    void setUp() {
        long superAdminId = adminAccounts.createUser("王敏");
        adminAccounts.assignRole(superAdminId, adminAccounts.presetRoleId("SUPER_ADMIN"));
        superAdmin = adminAccounts.bearerOf(superAdminId);
        windowStart =
                OffsetDateTime.of(2001, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)
                        .plusDays(2L * WINDOW_SEQ.getAndIncrement());
    }

    // ---------- 筛选 ----------

    @Test
    void filtersByEachConditionAndTheirCombination() throws Exception {
        long wang = adminAccounts.createUser("王敏");
        long zhang = adminAccounts.createUser("张婷");
        long a = insertLog(wang, "王敏", "route", "UPDATE", "SUCCESS", 1);
        long b = insertLog(wang, "王敏", "course", "DELETE", "FAILURE", 2);
        long c = insertLog(zhang, "张婷", "interview_question", "IMPORT", "SUCCESS", 3);
        long d = insertLog(zhang, "张婷", "interview_question", "IMPORT", "FAILURE", 4);
        long e = insertLog(zhang, "张婷", "course", "UPDATE", "SUCCESS", 5);

        assertThat(logIds(Map.of())).containsExactly(e, d, c, b, a);
        assertThat(logIds(Map.of("operatorId", String.valueOf(wang)))).containsExactly(b, a);
        assertThat(logIds(Map.of("module", "course"))).containsExactly(e, b);
        assertThat(logIds(Map.of("operationType", "IMPORT"))).containsExactly(d, c);
        assertThat(logIds(Map.of("result", "FAILURE"))).containsExactly(d, b);
        assertThat(
                        logIds(
                                Map.of(
                                        "operatorId", String.valueOf(zhang),
                                        "module", "interview_question",
                                        "operationType", "IMPORT",
                                        "result", "SUCCESS")))
                .containsExactly(c);
        assertThat(logIds(Map.of("operatorId", String.valueOf(zhang), "module", "course")))
                .containsExactly(e);

        // 时间范围是闭区间：只覆盖第 2–4 小时的日志
        JsonNode narrowed =
                data(
                        perform(
                                        get(LIST)
                                                .param(
                                                        "startTime",
                                                        windowStart.plusHours(2).toString())
                                                .param(
                                                        "endTime",
                                                        windowStart.plusHours(4).toString()))
                                .andExpect(status().isOk()));
        assertThat(ids(narrowed)).containsExactly(d, c, b);
    }

    @Test
    void listItemCarriesListFieldsAndModuleName() throws Exception {
        long wang = adminAccounts.createUser("王敏");
        long logId = insertLog(wang, "王敏", "sys_param", "UPDATE", "SUCCESS", 1);

        JsonNode item = data(list(Map.of())).get("items").get(0);
        assertThat(item.get("logId").asLong()).isEqualTo(logId);
        assertThat(item.get("operatorId").asLong()).isEqualTo(wang);
        assertThat(item.get("operatorName").asText()).isEqualTo("王敏");
        assertThat(item.get("module").asText()).isEqualTo("sys_param");
        assertThat(item.get("moduleName").asText()).isEqualTo("参数配置");
        assertThat(item.get("operationType").asText()).isEqualTo("UPDATE");
        assertThat(item.get("targetDesc").asText()).isEqualTo("对象" + 1);
        assertThat(item.get("result").asText()).isEqualTo("SUCCESS");
        assertThat(item.get("createdAt").asText()).endsWith("+08:00");
        // 列表不返回详情字段
        assertThat(item.has("detail")).isFalse();
        assertThat(item.has("clientIp")).isFalse();
    }

    @Test
    void unknownModuleOrOperatorReturnsEmptyPage() throws Exception {
        insertLog(null, "王敏", "route", "UPDATE", "SUCCESS", 1);

        JsonNode page = data(list(Map.of("module", "no_such_module")));
        assertThat(page.get("total").asLong()).isZero();
        assertThat(page.get("items")).isEmpty();
        assertThat(logIds(Map.of("operatorId", "999999999"))).isEmpty();
    }

    @Test
    void defaultsToLastSevenDaysWhenNoTimeRange() throws Exception {
        long operator = adminAccounts.createUser("刘洋");
        OffsetDateTime now = OffsetDateTime.now();
        long recent = insertLogAt(operator, "刘洋", "route", "UPDATE", "SUCCESS", now.minusDays(6));
        insertLogAt(operator, "刘洋", "route", "UPDATE", "SUCCESS", now.minusDays(8));

        JsonNode page =
                data(
                        perform(get(LIST).param("operatorId", String.valueOf(operator)))
                                .andExpect(status().isOk()));
        assertThat(ids(page)).containsExactly(recent);
    }

    @Test
    void rejectsInvalidTimeRangeAndFilterValues() throws Exception {
        String start = windowStart.toString();
        perform(get(LIST).param("startTime", start))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(
                        get(LIST)
                                .param("startTime", start)
                                .param("endTime", windowStart.minusSeconds(1).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(
                        get(LIST)
                                .param("startTime", start)
                                .param("endTime", windowStart.plusDays(367).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(
                        get(LIST)
                                .param("startTime", start)
                                .param("endTime", windowStart.plusDays(366).toString()))
                .andExpect(status().isOk());
        perform(get(LIST).param("startTime", "2026-12-08"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(get(LIST).param("operationType", "EXPORT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(get(LIST).param("result", "OK"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(get(LIST).param("pageSize", "101")).andExpect(status().isBadRequest());
    }

    // ---------- 分页与排序 ----------

    @Test
    void pagesInDescendingTimeOrderWithStableTieBreak() throws Exception {
        List<Long> expected = new ArrayList<>();
        for (int hour = 1; hour <= 11; hour++) {
            expected.add(0, insertLog(null, "王敏", "route", "UPDATE", "SUCCESS", hour));
        }
        // 同一时刻的两条按 ID 倒序
        long sameTimeFirst = insertLog(null, "王敏", "route", "UPDATE", "SUCCESS", 12);
        long sameTimeSecond = insertLog(null, "王敏", "route", "UPDATE", "SUCCESS", 12);
        expected.add(0, sameTimeFirst);
        expected.add(0, sameTimeSecond);

        List<Long> collected = new ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            JsonNode data = data(list(Map.of("page", String.valueOf(page), "pageSize", "5")));
            assertThat(data.get("total").asLong()).isEqualTo(13);
            assertThat(data.get("page").asLong()).isEqualTo(page);
            assertThat(data.get("pageSize").asLong()).isEqualTo(5);
            collected.addAll(ids(data));
        }
        assertThat(collected).containsExactlyElementsOf(expected);

        JsonNode beyond = data(list(Map.of("page", "4", "pageSize", "5")));
        assertThat(beyond.get("items")).isEmpty();
        assertThat(beyond.get("total").asLong()).isEqualTo(13);
    }

    // ---------- 操作人快照 ----------

    @Test
    void keepsOperatorNameSnapshotAfterRenameDisableAndDelete() throws Exception {
        long renamed = adminAccounts.createUser("刘洋");
        long deleted = adminAccounts.createUser("陈浩");
        long renamedLog = insertLog(renamed, "刘洋", "course", "UPDATE", "SUCCESS", 1);
        long deletedLog = insertLog(deleted, "陈浩", "student", "DISABLE", "SUCCESS", 2);

        jdbcTemplate.update(
                "UPDATE sys_user SET real_name = '刘洋洋', status = 'DISABLED' WHERE id = ?", renamed);
        jdbcTemplate.update("DELETE FROM sys_user WHERE id = ?", deleted);

        JsonNode page = data(list(Map.of()));
        assertThat(ids(page)).containsExactly(deletedLog, renamedLog);
        assertThat(page.get("items").get(0).get("operatorName").asText()).isEqualTo("陈浩");
        assertThat(page.get("items").get(0).get("operatorId").asLong()).isEqualTo(deleted);
        assertThat(page.get("items").get(1).get("operatorName").asText()).isEqualTo("刘洋");
        assertThat(logIds(Map.of("operatorId", String.valueOf(deleted))))
                .containsExactly(deletedLog);
        perform(get(LIST + "/" + deletedLog))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.operatorName").value("陈浩"));

        // 选项含已停用用户（显示当前姓名），已删除的用户不再出现
        JsonNode options =
                data(perform(get("/api/admin/options/sys-users")).andExpect(status().isOk()));
        assertThat(options)
                .filteredOn(option -> option.get("userId").asLong() == renamed)
                .singleElement()
                .satisfies(option -> assertThat(option.get("realName").asText()).isEqualTo("刘洋洋"));
        assertThat(options).noneMatch(option -> option.get("userId").asLong() == deleted);
    }

    // ---------- 登录失败 ----------

    @Test
    void failedLoginLogShowsAttemptedAccountAndIp() throws Exception {
        String attempted = "nobody_" + UUID.randomUUID().toString().substring(0, 8);
        // 日志时间取数据库容器的 now()，与 JVM 时钟可能有偏差，窗口放宽；尝试的账号唯一，足以定位
        OffsetDateTime before = OffsetDateTime.now().minusMinutes(10);
        mockMvc.perform(
                        post("/api/admin/auth/login")
                                .header("X-Real-IP", "203.0.113.25")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "username",
                                                        attempted,
                                                        "password",
                                                        "Wrong123"))))
                .andExpect(status().isUnauthorized());
        OffsetDateTime after = OffsetDateTime.now().plusMinutes(10);

        JsonNode page =
                data(
                        perform(
                                        get(LIST)
                                                .param("module", "sys_user")
                                                .param("operationType", "LOGIN")
                                                .param("result", "FAILURE")
                                                .param("startTime", before.toString())
                                                .param("endTime", after.toString())
                                                .param("pageSize", "100"))
                                .andExpect(status().isOk()));
        JsonNode item =
                assertThat(page.get("items"))
                        .filteredOn(node -> node.get("operatorName").asText().equals(attempted))
                        .singleElement()
                        .actual();
        assertThat(item.get("operatorId").isNull()).isTrue();
        assertThat(item.get("moduleName").asText()).isEqualTo("系统用户");
        assertThat(item.get("resultMessage").asText()).isNotBlank();

        JsonNode detail =
                data(
                        perform(get(LIST + "/" + item.get("logId").asLong()))
                                .andExpect(status().isOk()));
        assertThat(detail.get("operatorName").asText()).isEqualTo(attempted);
        assertThat(detail.get("targetDesc").asText()).isEqualTo(attempted);
        assertThat(detail.get("clientIp").asText()).isEqualTo("203.0.113.25");
    }

    // ---------- 详情 ----------

    @Test
    void detailReturnsAllFieldsIncludingStructuredDetail() throws Exception {
        long operator = adminAccounts.createUser("张婷");
        long logId =
                jdbcTemplate.queryForObject(
                        """
                        INSERT INTO sys_operation_log (operator_id, operator_name, module, operation_type,
                            target_type, target_id, target_desc, result, result_message, detail, client_ip, created_at)
                        VALUES (?, '张婷', 'interview_question', 'IMPORT', NULL, NULL, '大模型第4阶段面试题.xlsx',
                            'FAILURE', '第 7 行缺少难度', '{"failedRows":[{"row":7,"message":"缺少难度"}]}'::jsonb,
                            '2001:db8::1'::inet, ?)
                        RETURNING id
                        """,
                        Long.class,
                        operator,
                        Timestamp.from(windowStart.toInstant()));

        JsonNode detail = data(perform(get(LIST + "/" + logId)).andExpect(status().isOk()));
        assertThat(detail.get("logId").asLong()).isEqualTo(logId);
        assertThat(detail.get("operatorId").asLong()).isEqualTo(operator);
        assertThat(detail.get("moduleName").asText()).isEqualTo("面试题库");
        assertThat(detail.get("operationType").asText()).isEqualTo("IMPORT");
        assertThat(detail.get("result").asText()).isEqualTo("FAILURE");
        assertThat(detail.get("resultMessage").asText()).isEqualTo("第 7 行缺少难度");
        assertThat(detail.get("targetType").isNull()).isTrue();
        assertThat(detail.get("targetId").isNull()).isTrue();
        assertThat(detail.get("clientIp").asText()).isEqualTo("2001:db8::1");
        assertThat(detail.get("detail").get("failedRows").get(0).get("row").asInt()).isEqualTo(7);
        assertThat(OffsetDateTime.parse(detail.get("createdAt").asText()).toInstant())
                .isEqualTo(windowStart.toInstant());

        long withoutDetail = insertLog(operator, "张婷", "course", "UPDATE", "SUCCESS", 1);
        perform(get(LIST + "/" + withoutDetail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.detail").isEmpty())
                .andExpect(jsonPath("$.data.targetType").value("COURSE"));
    }

    @Test
    void detailOfMissingLogReturns404() throws Exception {
        perform(get(LIST + "/999999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- 权限 ----------

    @Test
    void requiresOperationLogViewPermission() throws Exception {
        long logId = insertLog(null, "王敏", "route", "UPDATE", "SUCCESS", 1);
        String withoutPermission =
                adminAccounts.newUserWithRole(
                        "赵雷", adminAccounts.createRole("无日志权限" + tag(), "sys_user:view"));
        String withPermission =
                adminAccounts.newUserWithRole(
                        "钱多", adminAccounts.createRole("日志查看" + tag(), "operation_log:view"));

        for (String path : List.of(LIST, LIST + "/" + logId)) {
            mockMvc.perform(get(path).header("Authorization", withoutPermission))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(path).header("Authorization", withPermission))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void optionsNeedOnlyLogin() throws Exception {
        String noPermission =
                adminAccounts.newUserWithRole("孙悦", adminAccounts.createRole("空角色" + tag()));

        mockMvc.perform(get("/api/admin/options/sys-users").header("Authorization", noPermission))
                .andExpect(status().isOk());
        JsonNode modules =
                data(
                        mockMvc.perform(
                                        get("/api/admin/options/modules")
                                                .header("Authorization", noPermission))
                                .andExpect(status().isOk()));
        assertThat(modules)
                .extracting(node -> node.get("module").asText())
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
        assertThat(modules.get(0).get("name").asText()).isEqualTo("数据看板");

        mockMvc.perform(get("/api/admin/options/sys-users")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/options/modules")).andExpect(status().isUnauthorized());
    }

    // ---------- 索引 ----------

    /**
     * 列表查询的三种条件形态都能走设计文档中的索引。测试库数据量小，规划器本来就倾向顺序扫描，所以关掉顺序扫描后看规划器能否只靠索引完成：
     * 能，说明条件和排序与索引匹配，数据量大时不会退化为全表扫描。SQL 与 OperationLogMapper.selectLogPage 保持一致。
     */
    @Test
    void listQueriesUseDesignedIndexes() {
        String base =
                "SELECT id FROM sys_operation_log WHERE created_at >= now() - interval '7 days'"
                        + " AND created_at <= now() %s ORDER BY created_at DESC, id DESC LIMIT 10";
        assertThat(explain(base.formatted(""))).contains("idx_sys_operation_log_time");
        assertThat(explain(base.formatted("AND operator_id = 1")))
                .contains("idx_sys_operation_log_operator");
        assertThat(explain(base.formatted("AND module = 'course'")))
                .contains("idx_sys_operation_log_module");
        assertThat(explain(base.formatted("AND result = 'FAILURE' AND operation_type = 'LOGIN'")))
                .contains("idx_sys_operation_log_time");
        assertThat(
                        explain(
                                "SELECT count(*) FROM sys_operation_log WHERE created_at >= now() -"
                                        + " interval '7 days' AND created_at <= now() AND module = 'course'"))
                .contains("idx_sys_operation_log_module")
                .doesNotContain("Seq Scan");
    }

    private String explain(String sql) {
        return jdbcTemplate.execute(
                (ConnectionCallback<String>)
                        connection -> {
                            try (Statement statement = connection.createStatement()) {
                                statement.execute("SET enable_seqscan = off");
                                StringBuilder plan = new StringBuilder();
                                try (ResultSet rows = statement.executeQuery("EXPLAIN " + sql)) {
                                    while (rows.next()) {
                                        plan.append(rows.getString(1)).append('\n');
                                    }
                                } finally {
                                    statement.execute("RESET enable_seqscan");
                                }
                                return plan.toString();
                            }
                        });
    }

    // ---------- 辅助 ----------

    /** 在本用例时间窗口的第 hour 小时写一条日志，操作对象为课程。 */
    private long insertLog(
            Long operatorId,
            String operatorName,
            String module,
            String operationType,
            String result,
            int hour) {
        return insertLogAt(
                operatorId,
                operatorName,
                module,
                operationType,
                result,
                windowStart.plusHours(hour),
                "对象" + hour);
    }

    private long insertLogAt(
            Long operatorId,
            String operatorName,
            String module,
            String operationType,
            String result,
            OffsetDateTime createdAt) {
        return insertLogAt(
                operatorId, operatorName, module, operationType, result, createdAt, "对象");
    }

    private long insertLogAt(
            Long operatorId,
            String operatorName,
            String module,
            String operationType,
            String result,
            OffsetDateTime createdAt,
            String targetDesc) {
        return jdbcTemplate.queryForObject(
                """
                INSERT INTO sys_operation_log (operator_id, operator_name, module, operation_type,
                    target_type, target_id, target_desc, result, result_message, client_ip, created_at)
                VALUES (?, ?, ?, ?, 'COURSE', 1, ?, ?, ?, '10.0.0.1'::inet, ?)
                RETURNING id
                """,
                Long.class,
                operatorId,
                operatorName,
                module,
                operationType,
                targetDesc,
                result,
                "FAILURE".equals(result) ? "被 3 条学习路线引用" : null,
                Timestamp.from(createdAt.toInstant()));
    }

    /** 在本用例时间窗口（1 天）内查询。 */
    private ResultActions list(Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder request =
                get(LIST)
                        .param("startTime", windowStart.toString())
                        .param("endTime", windowStart.plusDays(1).toString());
        params.forEach(request::param);
        return perform(request).andExpect(status().isOk());
    }

    private List<Long> logIds(Map<String, String> params) throws Exception {
        return ids(data(list(params)));
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("items").forEach(item -> ids.add(item.get("logId").asLong()));
        return ids;
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", superAdmin));
    }

    private JsonNode data(ResultActions result) throws Exception {
        return objectMapper
                .readTree(result.andReturn().getResponse().getContentAsString())
                .get("data");
    }

    private static String tag() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}

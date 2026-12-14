package com.zhiduoxing.modules.catalog;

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
import java.util.ArrayList;
import java.util.Collections;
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

/** 学科管理（ADM-10–15）：规则、权限点校验与操作日志。 */
@IntegrationTest
class SubjectManagementTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private ObjectMapper objectMapper;

    private String operator;

    @BeforeEach
    void setUp() {
        operator =
                adminAccounts.newUserWithRole("陈静", adminAccounts.presetRoleId("CONTENT_OPERATOR"));
    }

    @Test
    void listIsOrderedBySortOrderWithStageAndCourseCounts() throws Exception {
        long first = createSubject(uniqueName(), "ENABLED");
        long second = createSubject(uniqueName(), "DISABLED");
        long stageA = insertStage(first, "基础", 1);
        long stageB = insertStage(first, "进阶", 2);
        insertCourse(stageA);
        insertCourse(stageA);
        insertCourse(stageB);

        JsonNode subjects =
                data(perform(get("/api/admin/subjects"), operator).andExpect(status().isOk()));

        List<Integer> sortOrders = new ArrayList<>();
        subjects.forEach(subject -> sortOrders.add(subject.get("sortOrder").asInt()));
        assertThat(sortOrders).isSorted();
        JsonNode firstItem = find(subjects, first);
        assertThat(firstItem.get("status").asText()).isEqualTo("ENABLED");
        assertThat(firstItem.get("stageCount").asInt()).isEqualTo(2);
        assertThat(firstItem.get("courseCount").asInt()).isEqualTo(3);
        JsonNode secondItem = find(subjects, second);
        assertThat(secondItem.get("status").asText()).isEqualTo("DISABLED");
        assertThat(secondItem.get("stageCount").asInt()).isZero();
        assertThat(secondItem.get("courseCount").asInt()).isZero();
    }

    @Test
    void createTrimsNamePutsSubjectLastAndLogs() throws Exception {
        long existing = createSubject(uniqueName(), "ENABLED");
        String name = uniqueName();

        JsonNode created =
                data(
                        perform(
                                        post("/api/admin/subjects"),
                                        operator,
                                        Map.of("name", "  " + name + "  ", "status", "DISABLED"))
                                .andExpect(status().isCreated()));
        long subjectId = created.get("subjectId").asLong();

        Map<String, Object> row =
                jdbcTemplate.queryForMap(
                        "SELECT name, status, sort_order FROM subject WHERE id = ?", subjectId);
        assertThat(row.get("name")).isEqualTo(name);
        assertThat(row.get("status")).isEqualTo("DISABLED");
        assertThat((Integer) row.get("sort_order")).isGreaterThan(sortOrderOf(existing));
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT max(sort_order) FROM subject", Integer.class))
                .isEqualTo(row.get("sort_order"));
        assertThat(createLogsOf(subjectId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("module")).isEqualTo("subject");
                    assertThat(log.get("operation_type")).isEqualTo("CREATE");
                    assertThat(log.get("target_desc")).isEqualTo(name);
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                });
    }

    @Test
    void createValidatesNameLengthAndRequiresStatus() throws Exception {
        String thirtyTwo = "学".repeat(32);
        perform(
                        post("/api/admin/subjects"),
                        operator,
                        Map.of("name", "学".repeat(33), "status", "ENABLED"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(post("/api/admin/subjects"), operator, Map.of("name", "   ", "status", "ENABLED"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(post("/api/admin/subjects"), operator, Map.of("name", uniqueName()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        perform(
                        post("/api/admin/subjects"),
                        operator,
                        Map.of("name", uniqueName(), "status", "OPEN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        perform(
                        post("/api/admin/subjects"),
                        operator,
                        Map.of("name", thirtyTwo, "status", "ENABLED"))
                .andExpect(status().isCreated());
    }

    @Test
    void duplicateNameIsRejectedOnCreateAndUpdate() throws Exception {
        String taken = uniqueName();
        createSubject(taken, "ENABLED");
        long other = createSubject(uniqueName(), "ENABLED");

        perform(post("/api/admin/subjects"), operator, Map.of("name", taken, "status", "ENABLED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_NAME_DUPLICATED"));
        perform(put("/api/admin/subjects/" + other), operator, Map.of("name", " " + taken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_NAME_DUPLICATED"));
        assertThat(logsOf(other))
                .singleElement()
                .satisfies(log -> assertThat(log.get("result")).isEqualTo("FAILURE"));
    }

    @Test
    void updateRenamesKeepingOwnNameAllowedAndLogs() throws Exception {
        String oldName = uniqueName();
        long subjectId = createSubject(oldName, "ENABLED");
        String newName = uniqueName();

        perform(put("/api/admin/subjects/" + subjectId), operator, Map.of("name", newName))
                .andExpect(status().isOk());
        perform(put("/api/admin/subjects/" + subjectId), operator, Map.of("name", newName))
                .andExpect(status().isOk());

        assertThat(nameOf(subjectId)).isEqualTo(newName);
        assertThat(logsOf(subjectId))
                .hasSize(2)
                .allSatisfy(log -> assertThat(log.get("operation_type")).isEqualTo("UPDATE"));
        perform(put("/api/admin/subjects/99999999"), operator, Map.of("name", uniqueName()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void toggleStatusLogsOnlyRealChangesAndKeepsStudentRecords() throws Exception {
        long subjectId = createSubject(uniqueName(), "ENABLED");
        long stageId = insertStage(subjectId, "基础", 1);
        long progressId = insertPracticeProgress(stageId);

        perform(statusRequest(subjectId), operator, Map.of("status", "ENABLED"))
                .andExpect(status().isOk());
        assertThat(logsOf(subjectId)).isEmpty();

        perform(statusRequest(subjectId), operator, Map.of("status", "DISABLED"))
                .andExpect(status().isOk());
        perform(statusRequest(subjectId), operator, Map.of("status", "DISABLED"))
                .andExpect(status().isOk());
        assertThat(statusOf(subjectId)).isEqualTo("DISABLED");
        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM practice_progress WHERE id = ?",
                                Integer.class,
                                progressId))
                .isEqualTo(1);

        perform(statusRequest(subjectId), operator, Map.of("status", "ENABLED"))
                .andExpect(status().isOk());
        assertThat(logsOf(subjectId))
                .extracting(log -> log.get("operation_type"))
                .containsExactly("DISABLE", "ENABLE");
        perform(statusRequest(subjectId), operator, Map.of("status", "PAUSED"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reorderRewritesSortOrderInArrayOrderAndLogs() throws Exception {
        createSubject(uniqueName(), "ENABLED");
        createSubject(uniqueName(), "ENABLED");
        List<Long> ids = new ArrayList<>(allSubjectIds());
        Collections.reverse(ids);
        long before = orderLogCount();

        perform(put("/api/admin/subjects/order"), operator, Map.of("ids", ids))
                .andExpect(status().isOk());

        assertThat(allSubjectIds()).containsExactlyElementsOf(ids);
        for (int index = 0; index < ids.size(); index++) {
            assertThat(sortOrderOf(ids.get(index))).isEqualTo(index + 1);
        }
        assertThat(orderLogCount()).isEqualTo(before + 1);
    }

    @Test
    void reorderRejectsIdsThatAreNotExactlyAllSubjects() throws Exception {
        createSubject(uniqueName(), "ENABLED");
        createSubject(uniqueName(), "ENABLED");
        List<Long> ids = allSubjectIds();

        List<Long> missing = ids.subList(1, ids.size());
        List<Long> duplicated = new ArrayList<>(missing);
        duplicated.add(ids.get(1));
        List<Long> unknown = new ArrayList<>(missing);
        unknown.add(99999999L);
        for (List<Long> invalid : List.of(missing, duplicated, unknown)) {
            perform(put("/api/admin/subjects/order"), operator, Map.of("ids", invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ORDER_IDS_MISMATCH"));
        }
        assertThat(allSubjectIds()).containsExactlyElementsOf(ids);
    }

    @Test
    void deleteIsRejectedWhileStagesExist() throws Exception {
        long subjectId = createSubject(uniqueName(), "ENABLED");
        long stageId = insertStage(subjectId, "基础", 1);

        perform(delete("/api/admin/subjects/" + subjectId), operator)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_HAS_STAGES"));
        assertThat(statusOf(subjectId)).isEqualTo("ENABLED");

        jdbcTemplate.update("DELETE FROM subject_stage WHERE id = ?", stageId);
        perform(delete("/api/admin/subjects/" + subjectId), operator).andExpect(status().isOk());

        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM subject WHERE id = ?",
                                Integer.class,
                                subjectId))
                .isZero();
        assertThat(logsOf(subjectId))
                .extracting(log -> log.get("operation_type") + "/" + log.get("result"))
                .containsExactly("DELETE/FAILURE", "DELETE/SUCCESS");
        perform(delete("/api/admin/subjects/" + subjectId), operator)
                .andExpect(status().isNotFound());
    }

    @Test
    void endpointsRequireMatchingPermissions() throws Exception {
        long subjectId = createSubject(uniqueName(), "ENABLED");
        String nobody =
                adminAccounts.newUserWithRole("无权限", adminAccounts.createRole(uniqueName()));
        String viewer =
                adminAccounts.newUserWithRole(
                        "只读", adminAccounts.createRole(uniqueName(), "subject:view"));

        perform(get("/api/admin/subjects"), nobody).andExpect(status().isForbidden());
        perform(get("/api/admin/subjects"), viewer).andExpect(status().isOk());
        perform(
                        post("/api/admin/subjects"),
                        viewer,
                        Map.of("name", uniqueName(), "status", "ENABLED"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        perform(put("/api/admin/subjects/" + subjectId), viewer, Map.of("name", uniqueName()))
                .andExpect(status().isForbidden());
        perform(statusRequest(subjectId), viewer, Map.of("status", "DISABLED"))
                .andExpect(status().isForbidden());
        perform(put("/api/admin/subjects/order"), viewer, Map.of("ids", allSubjectIds()))
                .andExpect(status().isForbidden());
        perform(delete("/api/admin/subjects/" + subjectId), viewer)
                .andExpect(status().isForbidden());
        perform(get("/api/admin/subjects"), null).andExpect(status().isUnauthorized());

        assertThat(statusOf(subjectId)).isEqualTo("ENABLED");
        assertThat(logsOf(subjectId)).isEmpty();
    }

    private long createSubject(String name, String status) throws Exception {
        return data(perform(
                                post("/api/admin/subjects"),
                                operator,
                                Map.of("name", name, "status", status))
                        .andExpect(status().isCreated()))
                .get("subjectId")
                .asLong();
    }

    private long insertStage(long subjectId, String name, int sortOrder) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO subject_stage (subject_id, name, sort_order) VALUES (?, ?, ?) RETURNING id",
                Long.class,
                subjectId,
                name,
                sortOrder);
    }

    private void insertCourse(long stageId) {
        jdbcTemplate.update(
                "INSERT INTO course (subject_stage_id, name, sort_order, status) VALUES (?, ?, 1, 'ENABLED')",
                stageId,
                "课程-" + UUID.randomUUID());
    }

    private long insertPracticeProgress(long stageId) {
        long studentId =
                jdbcTemplate.queryForObject(
                        "INSERT INTO student (email, password_hash, nickname) VALUES (?, 'x', '小明') RETURNING id",
                        Long.class,
                        "s" + UUID.randomUUID().toString().substring(0, 12) + "@example.com");
        return jdbcTemplate.queryForObject(
                "INSERT INTO practice_progress (student_id, subject_stage_id, round_no) VALUES (?, ?, 1) RETURNING id",
                Long.class,
                studentId,
                stageId);
    }

    private static MockHttpServletRequestBuilder statusRequest(long subjectId) {
        return patch("/api/admin/subjects/" + subjectId + "/status");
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

    private static JsonNode find(JsonNode array, long subjectId) {
        for (JsonNode node : array) {
            if (node.get("subjectId").asLong() == subjectId) {
                return node;
            }
        }
        throw new AssertionError("未找到 subjectId=" + subjectId);
    }

    private List<Long> allSubjectIds() {
        return jdbcTemplate.queryForList(
                "SELECT id FROM subject ORDER BY sort_order, id", Long.class);
    }

    private int sortOrderOf(long subjectId) {
        return jdbcTemplate.queryForObject(
                "SELECT sort_order FROM subject WHERE id = ?", Integer.class, subjectId);
    }

    private String nameOf(long subjectId) {
        return jdbcTemplate.queryForObject(
                "SELECT name FROM subject WHERE id = ?", String.class, subjectId);
    }

    private String statusOf(long subjectId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM subject WHERE id = ?", String.class, subjectId);
    }

    /** 用例通过接口建学科，这里排除新增日志，只看后续操作。 */
    private List<Map<String, Object>> logsOf(long subjectId) {
        return jdbcTemplate.queryForList(
                "SELECT module, operation_type, target_desc, result FROM sys_operation_log"
                        + " WHERE target_type = 'SUBJECT' AND target_id = ? AND operation_type <> 'CREATE'"
                        + " ORDER BY id",
                subjectId);
    }

    private List<Map<String, Object>> createLogsOf(long subjectId) {
        return jdbcTemplate.queryForList(
                "SELECT module, operation_type, target_desc, result FROM sys_operation_log"
                        + " WHERE target_type = 'SUBJECT' AND target_id = ? AND operation_type = 'CREATE'",
                subjectId);
    }

    private long orderLogCount() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM sys_operation_log WHERE module = 'subject'"
                        + " AND operation_type = 'UPDATE' AND target_desc = '学科排序' AND result = 'SUCCESS'",
                Long.class);
    }

    private static String uniqueName() {
        return "学科-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

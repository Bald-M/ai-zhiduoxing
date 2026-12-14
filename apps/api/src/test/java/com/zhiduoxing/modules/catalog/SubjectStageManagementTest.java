package com.zhiduoxing.modules.catalog;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongConsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 学科阶段管理（ADM-16–20）与学科阶段选项（ADM-86）：规则、权限点校验与操作日志。 */
@IntegrationTest
class SubjectStageManagementTest {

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
    void listReturnsStagesInOrderWithStageNoAndAggregatedCounts() throws Exception {
        long subjectId = insertSubject("ENABLED");
        long second = insertStage(subjectId, "进阶", 20);
        long first = insertStage(subjectId, "基础", 10);
        long third = insertStage(subjectId, "实战", 30);
        insertCourse(first, "ENABLED");
        insertCourse(first, "DISABLED");
        insertPracticeQuestion(first, "ENABLED");
        insertPracticeQuestion(second, "DISABLED");
        insertPracticeQuestion(second, "ENABLED");
        insertInterviewQuestion(second, "ENABLED");
        long otherSubjectStage = insertStage(insertSubject("ENABLED"), "其他学科阶段", 1);
        insertCourse(otherSubjectStage, "ENABLED");

        JsonNode stages =
                data(perform(get(stagesPath(subjectId)), operator).andExpect(status().isOk()));

        assertThat(stages).hasSize(3);
        assertThat(ids(stages)).containsExactly(first, second, third);
        assertStage(stages.get(0), 1, "基础", 10, 2, 1, 0);
        assertStage(stages.get(1), 2, "进阶", 20, 0, 2, 1);
        assertStage(stages.get(2), 3, "实战", 30, 0, 0, 0);
        perform(get(stagesPath(99999999L)), operator)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void createTrimsNamePutsStageLastAndLogs() throws Exception {
        long subjectId = insertSubject("ENABLED");
        insertStage(subjectId, "基础", 5);

        long stageId = createStage(subjectId, "  进阶  ");

        Map<String, Object> row =
                jdbcTemplate.queryForMap(
                        "SELECT subject_id, name, sort_order FROM subject_stage WHERE id = ?",
                        stageId);
        assertThat(row.get("subject_id")).isEqualTo(subjectId);
        assertThat(row.get("name")).isEqualTo("进阶");
        assertThat(row.get("sort_order")).isEqualTo(6);
        long firstInEmptySubject = createStage(insertSubject("DISABLED"), "基础");
        assertThat(sortOrderOf(firstInEmptySubject)).isEqualTo(1);
        assertThat(logsOf(stageId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("module")).isEqualTo("subject");
                    assertThat(log.get("operation_type")).isEqualTo("CREATE");
                    assertThat(log.get("target_desc")).isEqualTo("进阶");
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                });
        perform(post(stagesPath(99999999L)), operator, Map.of("name", "基础"))
                .andExpect(status().isNotFound());
    }

    @Test
    void nameMustBeOneToSixtyFourCharacters() throws Exception {
        long subjectId = insertSubject("ENABLED");
        long stageId = insertStage(subjectId, "基础", 1);

        for (String invalid : List.of("阶".repeat(65), "   ", "")) {
            perform(post(stagesPath(subjectId)), operator, Map.of("name", invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
            perform(put(stagePath(stageId)), operator, Map.of("name", invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        perform(post(stagesPath(subjectId)), operator, Map.of()).andExpect(status().isBadRequest());

        createStage(subjectId, "阶".repeat(64));
        createStage(subjectId, "一");
    }

    @Test
    void nameIsUniqueWithinSubjectOnly() throws Exception {
        long subjectId = insertSubject("ENABLED");
        insertStage(subjectId, "基础", 1);
        long other = insertStage(subjectId, "进阶", 2);

        perform(post(stagesPath(subjectId)), operator, Map.of("name", "基础"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_STAGE_NAME_DUPLICATED"));
        perform(put(stagePath(other)), operator, Map.of("name", " 基础 "))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_STAGE_NAME_DUPLICATED"));
        assertThat(nameOf(other)).isEqualTo("进阶");
        assertThat(logsOf(other))
                .singleElement()
                .satisfies(log -> assertThat(log.get("result")).isEqualTo("FAILURE"));

        createStage(insertSubject("ENABLED"), "基础");
    }

    @Test
    void updateRenamesWithinSameSubjectAndLogs() throws Exception {
        long subjectId = insertSubject("ENABLED");
        long stageId = insertStage(subjectId, "基础", 1);
        long otherSubjectId = insertSubject("ENABLED");

        perform(
                        put(stagePath(stageId)),
                        operator,
                        Map.of("name", "Java 基础", "subjectId", otherSubjectId))
                .andExpect(status().isOk());
        perform(put(stagePath(stageId)), operator, Map.of("name", "Java 基础"))
                .andExpect(status().isOk());

        Map<String, Object> row =
                jdbcTemplate.queryForMap(
                        "SELECT subject_id, name FROM subject_stage WHERE id = ?", stageId);
        assertThat(row.get("name")).isEqualTo("Java 基础");
        assertThat(row.get("subject_id")).isEqualTo(subjectId);
        assertThat(logsOf(stageId))
                .hasSize(2)
                .allSatisfy(log -> assertThat(log.get("operation_type")).isEqualTo("UPDATE"));
        perform(put(stagePath(99999999L)), operator, Map.of("name", "基础"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void reorderRewritesSortOrderInArrayOrderAndLogs() throws Exception {
        long subjectId = insertSubject("ENABLED");
        long a = insertStage(subjectId, "A", 1);
        long b = insertStage(subjectId, "B", 2);
        long c = insertStage(subjectId, "C", 3);
        long otherSubjectStage = insertStage(insertSubject("ENABLED"), "X", 1);
        List<Long> ids = List.of(c, a, b);

        perform(put(orderPath(subjectId)), operator, Map.of("ids", ids)).andExpect(status().isOk());

        assertThat(stageIdsOf(subjectId)).containsExactlyElementsOf(ids);
        assertThat(sortOrderOf(c)).isEqualTo(1);
        assertThat(sortOrderOf(a)).isEqualTo(2);
        assertThat(sortOrderOf(b)).isEqualTo(3);
        assertThat(sortOrderOf(otherSubjectStage)).isEqualTo(1);
        JsonNode stages = data(perform(get(stagesPath(subjectId)), operator));
        assertThat(stages.get(0).get("stageNo").asInt()).isEqualTo(1);
        assertThat(stages.get(0).get("subjectStageId").asLong()).isEqualTo(c);
        List<Map<String, Object>> orderLogs =
                jdbcTemplate.queryForList(
                        "SELECT target_id, target_desc, detail::text AS detail FROM sys_operation_log"
                                + " WHERE target_type = 'SUBJECT_STAGE' AND operation_type = 'UPDATE'"
                                + " AND target_desc = ? AND result = 'SUCCESS'",
                        subjectNameOf(subjectId) + " · 学科阶段排序");
        assertThat(orderLogs)
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("target_id")).isNull();
                    assertThat((String) log.get("detail")).contains(String.valueOf(subjectId));
                });
    }

    @Test
    void reorderRejectsIdsThatAreNotExactlyAllStagesOfSubject() throws Exception {
        long subjectId = insertSubject("ENABLED");
        long a = insertStage(subjectId, "A", 1);
        long b = insertStage(subjectId, "B", 2);
        long otherSubjectStage = insertStage(insertSubject("ENABLED"), "X", 1);

        for (List<Long> invalid :
                List.of(
                        List.of(a),
                        List.of(a, a),
                        List.of(a, b, b),
                        List.of(a, otherSubjectStage),
                        List.of(a, b, otherSubjectStage),
                        List.of(a, b, 99999999L))) {
            perform(put(orderPath(subjectId)), operator, Map.of("ids", invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ORDER_IDS_MISMATCH"));
        }
        assertThat(stageIdsOf(subjectId)).containsExactly(a, b);
        perform(put(orderPath(99999999L)), operator, Map.of("ids", List.of()))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteIsRejectedWhileCoursesExist() throws Exception {
        assertDeleteRejectedWhenStageHas(
                stageId -> insertCourse(stageId, "DISABLED"), "该阶段下还有 1 门课程、0 道刷题题目、0 道面试题，不能删除");
    }

    @Test
    void deleteIsRejectedWhilePracticeQuestionsExist() throws Exception {
        assertDeleteRejectedWhenStageHas(
                stageId -> insertPracticeQuestion(stageId, "DISABLED"),
                "该阶段下还有 0 门课程、1 道刷题题目、0 道面试题，不能删除");
    }

    @Test
    void deleteIsRejectedWhileInterviewQuestionsExist() throws Exception {
        assertDeleteRejectedWhenStageHas(
                stageId -> insertInterviewQuestion(stageId, "DISABLED"),
                "该阶段下还有 0 门课程、0 道刷题题目、1 道面试题，不能删除");
    }

    @Test
    void deleteMessageListsEveryKindOfCount() throws Exception {
        long stageId = insertStage(insertSubject("ENABLED"), "基础", 1);
        insertCourse(stageId, "ENABLED");
        insertCourse(stageId, "ENABLED");
        insertPracticeQuestion(stageId, "ENABLED");
        insertPracticeQuestion(stageId, "ENABLED");
        insertPracticeQuestion(stageId, "ENABLED");
        insertInterviewQuestion(stageId, "ENABLED");

        perform(delete(stagePath(stageId)), operator)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_STAGE_IN_USE"))
                .andExpect(jsonPath("$.message").value("该阶段下还有 2 门课程、3 道刷题题目、1 道面试题，不能删除"));
    }

    @Test
    void deletingAllStagesAllowsSubjectToBeDeleted() throws Exception {
        long subjectId = insertSubject("ENABLED");
        long a = createStage(subjectId, "基础");
        long b = createStage(subjectId, "进阶");

        perform(delete("/api/admin/subjects/" + subjectId), operator)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_HAS_STAGES"));
        perform(delete(stagePath(a)), operator).andExpect(status().isOk());
        perform(delete(stagePath(b)), operator).andExpect(status().isOk());
        perform(delete("/api/admin/subjects/" + subjectId), operator).andExpect(status().isOk());

        assertThat(
                        jdbcTemplate.queryForObject(
                                "SELECT count(*) FROM subject WHERE id = ?",
                                Integer.class,
                                subjectId))
                .isZero();
        assertThat(logsOf(a))
                .extracting(log -> log.get("operation_type") + "/" + log.get("result"))
                .containsExactly("CREATE/SUCCESS", "DELETE/SUCCESS");
        perform(delete(stagePath(a)), operator).andExpect(status().isNotFound());
    }

    @Test
    void optionsIncludeDisabledSubjectsWithOrderedStages() throws Exception {
        long enabled = insertSubject("ENABLED");
        long disabled = insertSubject("DISABLED");
        long empty = insertSubject("ENABLED");
        long later = insertStage(enabled, "进阶", 2);
        long earlier = insertStage(enabled, "基础", 1);
        long disabledStage = insertStage(disabled, "基础", 1);
        String viewerWithoutPermission =
                adminAccounts.newUserWithRole("无权限", adminAccounts.createRole(uniqueName()));

        JsonNode options =
                data(
                        perform(get("/api/admin/options/subjects"), viewerWithoutPermission)
                                .andExpect(status().isOk()));

        List<Integer> sortOrders = new ArrayList<>();
        options.forEach(
                option -> sortOrders.add(subjectSortOrderOf(option.get("subjectId").asLong())));
        assertThat(sortOrders).isSorted();
        JsonNode enabledOption = find(options, enabled);
        assertThat(enabledOption.get("status").asText()).isEqualTo("ENABLED");
        JsonNode stages = enabledOption.get("stages");
        assertThat(ids(stages)).containsExactly(earlier, later);
        assertThat(stages.get(0).get("stageNo").asInt()).isEqualTo(1);
        assertThat(stages.get(0).get("name").asText()).isEqualTo("基础");
        assertThat(stages.get(1).get("stageNo").asInt()).isEqualTo(2);
        JsonNode disabledOption = find(options, disabled);
        assertThat(disabledOption.get("status").asText()).isEqualTo("DISABLED");
        assertThat(ids(disabledOption.get("stages"))).containsExactly(disabledStage);
        assertThat(find(options, empty).get("stages")).isEmpty();
        perform(get("/api/admin/options/subjects"), null).andExpect(status().isUnauthorized());
    }

    @Test
    void endpointsRequireMatchingPermissions() throws Exception {
        long subjectId = insertSubject("ENABLED");
        long stageId = insertStage(subjectId, "基础", 1);
        String nobody =
                adminAccounts.newUserWithRole("无权限", adminAccounts.createRole(uniqueName()));
        String viewer =
                adminAccounts.newUserWithRole(
                        "只读", adminAccounts.createRole(uniqueName(), "subject:view"));
        String creatorAndDeleter =
                adminAccounts.newUserWithRole(
                        "非编辑",
                        adminAccounts.createRole(
                                uniqueName(), "subject:view", "subject:create", "subject:delete"));
        String editor =
                adminAccounts.newUserWithRole(
                        "编辑",
                        adminAccounts.createRole(uniqueName(), "subject:view", "subject:update"));

        perform(get(stagesPath(subjectId)), nobody).andExpect(status().isForbidden());
        perform(get(stagesPath(subjectId)), viewer).andExpect(status().isOk());
        for (String forbidden : List.of(viewer, creatorAndDeleter)) {
            perform(post(stagesPath(subjectId)), forbidden, Map.of("name", "进阶"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            perform(put(stagePath(stageId)), forbidden, Map.of("name", "进阶"))
                    .andExpect(status().isForbidden());
            perform(put(orderPath(subjectId)), forbidden, Map.of("ids", List.of(stageId)))
                    .andExpect(status().isForbidden());
            perform(delete(stagePath(stageId)), forbidden).andExpect(status().isForbidden());
        }
        perform(get(stagesPath(subjectId)), null).andExpect(status().isUnauthorized());
        assertThat(nameOf(stageId)).isEqualTo("基础");
        assertThat(logsOf(stageId)).isEmpty();

        long created = createStage(subjectId, "进阶", editor);
        perform(put(stagePath(created)), editor, Map.of("name", "进阶二")).andExpect(status().isOk());
        perform(put(orderPath(subjectId)), editor, Map.of("ids", List.of(created, stageId)))
                .andExpect(status().isOk());
        perform(delete(stagePath(created)), editor).andExpect(status().isOk());
    }

    private void assertDeleteRejectedWhenStageHas(LongConsumer addContent, String message)
            throws Exception {
        long stageId = insertStage(insertSubject("ENABLED"), "基础", 1);
        addContent.accept(stageId);

        perform(delete(stagePath(stageId)), operator)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_STAGE_IN_USE"))
                .andExpect(jsonPath("$.message").value(message));

        assertThat(nameOf(stageId)).isEqualTo("基础");
        assertThat(logsOf(stageId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("operation_type")).isEqualTo("DELETE");
                    assertThat(log.get("result")).isEqualTo("FAILURE");
                });
    }

    private static void assertStage(
            JsonNode stage,
            int stageNo,
            String name,
            int sortOrder,
            int courseCount,
            int practiceQuestionCount,
            int interviewQuestionCount) {
        assertThat(stage.get("stageNo").asInt()).isEqualTo(stageNo);
        assertThat(stage.get("name").asText()).isEqualTo(name);
        assertThat(stage.get("sortOrder").asInt()).isEqualTo(sortOrder);
        assertThat(stage.get("courseCount").asInt()).isEqualTo(courseCount);
        assertThat(stage.get("practiceQuestionCount").asInt()).isEqualTo(practiceQuestionCount);
        assertThat(stage.get("interviewQuestionCount").asInt()).isEqualTo(interviewQuestionCount);
    }

    private long createStage(long subjectId, String name) throws Exception {
        return createStage(subjectId, name, operator);
    }

    private long createStage(long subjectId, String name, String bearer) throws Exception {
        return data(perform(post(stagesPath(subjectId)), bearer, Map.of("name", name))
                        .andExpect(status().isCreated()))
                .get("subjectStageId")
                .asLong();
    }

    private long insertSubject(String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO subject (name, sort_order, status)"
                        + " VALUES (?, (SELECT COALESCE(max(sort_order), 0) + 1 FROM subject), ?)"
                        + " RETURNING id",
                Long.class,
                uniqueName(),
                status);
    }

    private long insertStage(long subjectId, String name, int sortOrder) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO subject_stage (subject_id, name, sort_order) VALUES (?, ?, ?) RETURNING id",
                Long.class,
                subjectId,
                name,
                sortOrder);
    }

    private void insertCourse(long stageId, String status) {
        jdbcTemplate.update(
                "INSERT INTO course (subject_stage_id, name, sort_order, status) VALUES (?, ?, 1, ?)",
                stageId,
                "课程-" + UUID.randomUUID(),
                status);
    }

    private void insertPracticeQuestion(long stageId, String status) {
        jdbcTemplate.update(
                "INSERT INTO practice_question"
                        + " (subject_stage_id, question_type, difficulty, stem, correct_answer, sort_order, status)"
                        + " VALUES (?, 'TRUE_FALSE', 1, 'Java 是面向对象语言', 'true'::jsonb, 1, ?)",
                stageId,
                status);
    }

    private void insertInterviewQuestion(long stageId, String status) {
        jdbcTemplate.update(
                "INSERT INTO interview_question"
                        + " (subject_stage_id, difficulty, stem, reference_answer, key_points, status)"
                        + " VALUES (?, 2, '说说 HashMap 的扩容', '容量翻倍并重新分布', '[\"扩容\"]'::jsonb, ?)",
                stageId,
                status);
    }

    private static String stagesPath(long subjectId) {
        return "/api/admin/subjects/" + subjectId + "/stages";
    }

    private static String orderPath(long subjectId) {
        return stagesPath(subjectId) + "/order";
    }

    private static String stagePath(long stageId) {
        return "/api/admin/subject-stages/" + stageId;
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

    private static List<Long> ids(JsonNode stages) {
        List<Long> ids = new ArrayList<>();
        stages.forEach(stage -> ids.add(stage.get("subjectStageId").asLong()));
        return ids;
    }

    private static JsonNode find(JsonNode options, long subjectId) {
        for (JsonNode node : options) {
            if (node.get("subjectId").asLong() == subjectId) {
                return node;
            }
        }
        throw new AssertionError("未找到 subjectId=" + subjectId);
    }

    private List<Long> stageIdsOf(long subjectId) {
        return jdbcTemplate.queryForList(
                "SELECT id FROM subject_stage WHERE subject_id = ? ORDER BY sort_order, id",
                Long.class,
                subjectId);
    }

    private int sortOrderOf(long stageId) {
        return jdbcTemplate.queryForObject(
                "SELECT sort_order FROM subject_stage WHERE id = ?", Integer.class, stageId);
    }

    private int subjectSortOrderOf(long subjectId) {
        return jdbcTemplate.queryForObject(
                "SELECT sort_order FROM subject WHERE id = ?", Integer.class, subjectId);
    }

    private String nameOf(long stageId) {
        return jdbcTemplate.queryForObject(
                "SELECT name FROM subject_stage WHERE id = ?", String.class, stageId);
    }

    private String subjectNameOf(long subjectId) {
        return jdbcTemplate.queryForObject(
                "SELECT name FROM subject WHERE id = ?", String.class, subjectId);
    }

    private List<Map<String, Object>> logsOf(long stageId) {
        return jdbcTemplate.queryForList(
                "SELECT module, operation_type, target_desc, result FROM sys_operation_log"
                        + " WHERE target_type = 'SUBJECT_STAGE' AND target_id = ? ORDER BY id",
                stageId);
    }

    private static String uniqueName() {
        return "学科-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

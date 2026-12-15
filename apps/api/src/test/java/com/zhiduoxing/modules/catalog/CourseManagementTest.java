package com.zhiduoxing.modules.catalog;

import static com.zhiduoxing.modules.catalog.CatalogTestSupport.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 课程维护（ADM-21–27）：规则、聚合查询、权限点校验与操作日志。 */
@IntegrationTest
class CourseManagementTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private CatalogTestSupport support;

    private String operator;
    private long subjectId;
    private long stageA;
    private long stageB;

    @BeforeEach
    void setUp() {
        operator =
                adminAccounts.newUserWithRole("陈静", adminAccounts.presetRoleId("CONTENT_OPERATOR"));
        subjectId = support.insertSubject(unique("学科"));
        stageA = support.insertStage(subjectId, "基础");
        stageB = support.insertStage(subjectId, "进阶");
    }

    @Test
    void listFiltersSortsAndAggregatesCounts() throws Exception {
        long second = support.insertCourse(stageB, unique("向量数据库实战"), "ENABLED");
        long first = support.insertCourse(stageA, unique("大模型基础"), "ENABLED");
        long disabled = support.insertCourse(stageA, unique("旧版课程"), "DISABLED");
        support.insertLesson(first, "第一课");
        support.insertLesson(first, "第二课");
        support.insertRouteReferencing(first);
        support.insertRouteReferencing(first);
        support.insertRouteReferencing(second);

        JsonNode page =
                support.data(
                        support.perform(
                                        get("/api/admin/courses")
                                                .param("subjectId", String.valueOf(subjectId))
                                                .param("pageSize", "10"),
                                        operator)
                                .andExpect(status().isOk()));

        assertThat(page.get("total").asLong()).isEqualTo(3);
        assertThat(ids(page.get("items"))).containsExactly(first, disabled, second);
        JsonNode firstItem = page.get("items").get(0);
        assertThat(firstItem.get("lessonCount").asInt()).isEqualTo(2);
        assertThat(firstItem.get("referencedRouteCount").asInt()).isEqualTo(2);
        assertThat(firstItem.get("stage").get("subjectId").asLong()).isEqualTo(subjectId);
        assertThat(firstItem.get("stage").get("subjectStageId").asLong()).isEqualTo(stageA);
        assertThat(firstItem.get("stage").get("stageNo").asInt()).isEqualTo(1);
        assertThat(firstItem.get("stage").get("stageName").asText()).isEqualTo("基础");
        JsonNode secondItem = page.get("items").get(2);
        assertThat(secondItem.get("stage").get("stageNo").asInt()).isEqualTo(2);
        assertThat(secondItem.get("lessonCount").asInt()).isZero();
        assertThat(secondItem.get("referencedRouteCount").asInt()).isEqualTo(1);
        assertThat(page.get("summary").get("allCount").asLong())
                .isEqualTo(jdbc.queryForObject("SELECT count(*) FROM course", Long.class));

        assertThat(listIds(Map.of("subjectStageId", String.valueOf(stageA))))
                .containsExactly(first, disabled);
        assertThat(listIds(Map.of("subjectId", String.valueOf(subjectId), "status", "DISABLED")))
                .containsExactly(disabled);
        String keyword = nameOf(second).substring(0, 6);
        assertThat(listIds(Map.of("keyword", keyword))).containsExactly(second);
        // LIKE 通配符按字面匹配
        assertThat(listIds(Map.of("subjectId", String.valueOf(subjectId), "keyword", "%")))
                .isEmpty();
        JsonNode paged =
                support.data(
                        support.perform(
                                get("/api/admin/courses")
                                        .param("subjectId", String.valueOf(subjectId))
                                        .param("page", "2")
                                        .param("pageSize", "2"),
                                operator));
        assertThat(ids(paged.get("items"))).containsExactly(second);
        assertThat(paged.get("total").asLong()).isEqualTo(3);
    }

    @Test
    void listRejectsInvalidQuery() throws Exception {
        support.perform(get("/api/admin/courses").param("status", "OPEN"), operator)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        support.perform(get("/api/admin/courses").param("pageSize", "101"), operator)
                .andExpect(status().isBadRequest());
    }

    @Test
    void detailReturnsLessonsWithLearningRecordFlagsAndReferencingRoutes() throws Exception {
        long courseId = support.insertCourse(stageA, unique("课程"), "ENABLED");
        long plain = support.insertLesson(courseId, "无记录");
        long visited = support.insertLesson(courseId, "有足迹");
        long completed = support.insertLesson(courseId, "已学完");
        jdbc.update("UPDATE lesson SET page_no = 3 WHERE id = ?", visited);
        support.insertFootprint(visited);
        support.insertCompletion(completed);
        long routeId = support.insertRouteReferencing(courseId);

        JsonNode detail =
                support.data(
                        support.perform(get("/api/admin/courses/" + courseId), operator)
                                .andExpect(status().isOk()));

        assertThat(detail.get("stage").get("subjectStageId").asLong()).isEqualTo(stageA);
        JsonNode lessons = detail.get("lessons");
        assertThat(lessons).hasSize(3);
        assertThat(lessons.get(0).get("lessonId").asLong()).isEqualTo(plain);
        assertThat(lessons.get(0).get("hasLearningRecords").asBoolean()).isFalse();
        assertThat(lessons.get(0).get("video").get("pageNo").isNull()).isTrue();
        assertThat(lessons.get(0).get("video").get("videoUrl").asText())
                .isEqualTo("https://www.bilibili.com/video/BV1Xh4y1R7mK");
        assertThat(lessons.get(1).get("hasLearningRecords").asBoolean()).isTrue();
        assertThat(lessons.get(1).get("video").get("videoUrl").asText())
                .isEqualTo("https://www.bilibili.com/video/BV1Xh4y1R7mK?p=3");
        assertThat(lessons.get(2).get("hasLearningRecords").asBoolean()).isTrue();
        assertThat(detail.get("referencedRoutes")).hasSize(1);
        assertThat(detail.get("referencedRoutes").get(0).get("routeId").asLong())
                .isEqualTo(routeId);

        support.perform(get("/api/admin/courses/999999999"), operator)
                .andExpect(status().isNotFound());
    }

    @Test
    void createDefaultsToLastInStageTrimsInputAndLogs() throws Exception {
        long existing = support.insertCourse(stageA, unique("课程"), "ENABLED");
        String name = unique("新课程");

        JsonNode created =
                support.data(
                        support.perform(
                                        post("/api/admin/courses"),
                                        operator,
                                        Map.of(
                                                "subjectStageId",
                                                stageA,
                                                "name",
                                                "  " + name + "  ",
                                                "description",
                                                "   ",
                                                "status",
                                                "ENABLED"))
                                .andExpect(status().isCreated()));
        long courseId = created.get("courseId").asLong();

        Map<String, Object> row =
                jdbc.queryForMap(
                        "SELECT name, description, status, sort_order FROM course WHERE id = ?",
                        courseId);
        assertThat(row.get("name")).isEqualTo(name);
        assertThat(row.get("description")).isNull();
        assertThat(row.get("status")).isEqualTo("ENABLED");
        assertThat((Integer) row.get("sort_order")).isEqualTo(sortOrderOf(existing) + 1);
        assertThat(support.logsOf("COURSE", courseId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("module")).isEqualTo("course");
                    assertThat(log.get("operation_type")).isEqualTo("CREATE");
                    assertThat(log.get("target_desc")).isEqualTo(name);
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                });
    }

    @Test
    void createValidatesFieldsAndStageExistence() throws Exception {
        Map<String, Object> valid = createBody(unique("课程"));
        assertValidationFailed(with(valid, "name", "课".repeat(101)));
        assertValidationFailed(with(valid, "name", "  "));
        assertValidationFailed(with(valid, "description", "简".repeat(501)));
        assertValidationFailed(with(valid, "status", "OPEN"));
        assertValidationFailed(with(valid, "subjectStageId", null));
        support.perform(
                        post("/api/admin/courses"),
                        operator,
                        with(valid, "subjectStageId", 999999999))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("subjectStageId"));

        Map<String, Object> boundary =
                createBody("课".repeat(90) + unique("").substring(1, 9) + "末尾");
        boundary.put("description", "简".repeat(500));
        support.perform(post("/api/admin/courses"), operator, boundary)
                .andExpect(status().isCreated());
    }

    @Test
    void duplicateNameIsRejectedOnCreateAndUpdate() throws Exception {
        String taken = unique("重名课程");
        support.insertCourse(stageA, taken, "ENABLED");
        long other = support.insertCourse(stageA, unique("课程"), "ENABLED");

        support.perform(post("/api/admin/courses"), operator, createBody(taken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COURSE_NAME_DUPLICATED"));
        support.perform(
                        put("/api/admin/courses/" + other),
                        operator,
                        Map.of("subjectStageId", stageA, "name", taken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COURSE_NAME_DUPLICATED"));
        assertThat(support.logsOf("COURSE", other))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("result")).isEqualTo("FAILURE");
                    assertThat(log.get("result_message")).isEqualTo("课程名已存在");
                });
    }

    @Test
    void updateInSameStageKeepsPositionAndReportsNoAffectedRoutes() throws Exception {
        long courseId = support.insertCourse(stageA, unique("课程"), "ENABLED");
        support.insertCourse(stageA, unique("课程"), "ENABLED");
        support.insertRouteReferencing(courseId);
        int sortOrder = sortOrderOf(courseId);
        String newName = unique("改名");

        JsonNode result =
                support.data(
                        support.perform(
                                        put("/api/admin/courses/" + courseId),
                                        operator,
                                        Map.of(
                                                "subjectStageId", stageA,
                                                "name", newName,
                                                "description", "新的简介"))
                                .andExpect(status().isOk()));

        assertThat(result.get("affectedRouteCount").asInt()).isZero();
        assertThat(nameOf(courseId)).isEqualTo(newName);
        assertThat(sortOrderOf(courseId)).isEqualTo(sortOrder);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT description FROM course WHERE id = ?",
                                String.class,
                                courseId))
                .isEqualTo("新的简介");
        assertThat(support.logsOf("COURSE", courseId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("operation_type")).isEqualTo("UPDATE");
                    assertThat(log.get("target_desc")).isEqualTo(newName);
                });

        // 简介可以清空
        support.perform(
                        put("/api/admin/courses/" + courseId),
                        operator,
                        Map.of("subjectStageId", stageA, "name", newName, "description", ""))
                .andExpect(status().isOk());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT description FROM course WHERE id = ?",
                                String.class,
                                courseId))
                .isNull();
    }

    @Test
    void changingStageMovesCourseToEndOfNewStageAndReturnsAffectedRoutes() throws Exception {
        long courseId = support.insertCourse(stageA, unique("课程"), "ENABLED");
        long lastInB = support.insertCourse(stageB, unique("课程"), "ENABLED");
        support.insertCourse(stageB, unique("课程"), "ENABLED");
        support.insertRouteReferencing(courseId);
        support.insertRouteReferencing(courseId);
        int maxInB =
                jdbc.queryForObject(
                        "SELECT max(sort_order) FROM course WHERE subject_stage_id = ?",
                        Integer.class,
                        stageB);

        JsonNode result =
                support.data(
                        support.perform(
                                        put("/api/admin/courses/" + courseId),
                                        operator,
                                        Map.of("subjectStageId", stageB, "name", nameOf(courseId)))
                                .andExpect(status().isOk()));

        assertThat(result.get("affectedRouteCount").asInt()).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT subject_stage_id FROM course WHERE id = ?",
                                Long.class,
                                courseId))
                .isEqualTo(stageB);
        assertThat(sortOrderOf(courseId)).isEqualTo(maxInB + 1);
        assertThat(sortOrderOf(courseId)).isGreaterThan(sortOrderOf(lastInB));
        assertThat(support.logsOf("COURSE", courseId).getFirst().get("detail").toString())
                .contains("\"affectedRouteCount\": 2");

        support.perform(
                        put("/api/admin/courses/" + courseId),
                        operator,
                        Map.of("subjectStageId", 999999999, "name", nameOf(courseId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void toggleStatusLogsOnlyRealChanges() throws Exception {
        long courseId = support.insertCourse(stageA, unique("课程"), "ENABLED");

        support.perform(statusRequest(courseId), operator, Map.of("status", "ENABLED"))
                .andExpect(status().isOk());
        assertThat(support.logsOf("COURSE", courseId)).isEmpty();

        support.perform(statusRequest(courseId), operator, Map.of("status", "DISABLED"))
                .andExpect(status().isOk());
        support.perform(statusRequest(courseId), operator, Map.of("status", "DISABLED"))
                .andExpect(status().isOk());
        support.perform(statusRequest(courseId), operator, Map.of("status", "ENABLED"))
                .andExpect(status().isOk());

        assertThat(support.logsOf("COURSE", courseId))
                .extracting(log -> log.get("operation_type"))
                .containsExactly("DISABLE", "ENABLE");
        support.perform(statusRequest(courseId), operator, Map.of("status", "OPEN"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reorderRewritesSortOrderWithinStageAndLogs() throws Exception {
        long a = support.insertCourse(stageA, unique("课程"), "ENABLED");
        long b = support.insertCourse(stageA, unique("课程"), "ENABLED");
        long c = support.insertCourse(stageA, unique("课程"), "ENABLED");
        support.insertCourse(stageB, unique("课程"), "ENABLED");

        support.perform(
                        put("/api/admin/subject-stages/" + stageA + "/courses/order"),
                        operator,
                        Map.of("ids", List.of(c, a, b)))
                .andExpect(status().isOk());

        assertThat(listIds(Map.of("subjectStageId", String.valueOf(stageA))))
                .containsExactly(c, a, b);
        String subjectName =
                jdbc.queryForObject(
                        "SELECT name FROM subject WHERE id = ?", String.class, subjectId);
        assertThat(support.logsByDesc("COURSE", subjectName + " · 基础 · 课程排序"))
                .singleElement()
                .satisfies(log -> assertThat(log.get("result")).isEqualTo("SUCCESS"));
    }

    @Test
    void reorderRejectsIdsThatAreNotExactlyTheStageCourses() throws Exception {
        long a = support.insertCourse(stageA, unique("课程"), "ENABLED");
        long b = support.insertCourse(stageA, unique("课程"), "ENABLED");
        long inOtherStage = support.insertCourse(stageB, unique("课程"), "ENABLED");
        String path = "/api/admin/subject-stages/" + stageA + "/courses/order";

        for (List<Long> ids :
                List.of(
                        List.of(a),
                        List.of(a, b, inOtherStage),
                        List.of(a, a),
                        List.of(b, inOtherStage))) {
            support.perform(put(path), operator, Map.of("ids", ids))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ORDER_IDS_MISMATCH"));
        }
        support.perform(put(path), operator, Map.of("ids", List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        support.perform(
                        put("/api/admin/subject-stages/999999999/courses/order"),
                        operator,
                        Map.of("ids", List.of(a)))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteIsRejectedWhileReferencedByRoutes() throws Exception {
        long courseId = support.insertCourse(stageA, unique("课程"), "ENABLED");
        support.insertRouteReferencing(courseId);
        support.insertRouteReferencing(courseId);

        support.perform(delete("/api/admin/courses/" + courseId), operator)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COURSE_REFERENCED_BY_ROUTE"))
                .andExpect(jsonPath("$.message").value("该课程被 2 条学习路线引用，不能删除，只能停用"));

        assertThat(courseExists(courseId)).isTrue();
        assertThat(support.logsOf("COURSE", courseId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("operation_type")).isEqualTo("DELETE");
                    assertThat(log.get("result")).isEqualTo("FAILURE");
                });
    }

    @Test
    void deleteIsRejectedWhileLessonsHaveFootprintsOrCompletions() throws Exception {
        long withFootprint = support.insertCourse(stageA, unique("课程"), "ENABLED");
        support.insertFootprint(support.insertLesson(withFootprint, "第一课"));
        long withCompletion = support.insertCourse(stageA, unique("课程"), "ENABLED");
        support.insertLesson(withCompletion, "第一课");
        support.insertCompletion(support.insertLesson(withCompletion, "第二课"));

        for (long courseId : List.of(withFootprint, withCompletion)) {
            support.perform(delete("/api/admin/courses/" + courseId), operator)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("COURSE_HAS_LEARNING_RECORDS"));
            assertThat(courseExists(courseId)).isTrue();
        }
    }

    @Test
    void deleteRemovesCourseAndItsLessonsInOneGoAndLogs() throws Exception {
        long courseId = support.insertCourse(stageA, unique("课程"), "DISABLED");
        support.insertLesson(courseId, "第一课");
        support.insertLesson(courseId, "第二课");
        String name = nameOf(courseId);

        support.perform(delete("/api/admin/courses/" + courseId), operator)
                .andExpect(status().isOk());

        assertThat(courseExists(courseId)).isFalse();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM lesson WHERE course_id = ?",
                                Integer.class,
                                courseId))
                .isZero();
        assertThat(support.logsOf("COURSE", courseId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("operation_type")).isEqualTo("DELETE");
                    assertThat(log.get("target_desc")).isEqualTo(name);
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                });
        support.perform(delete("/api/admin/courses/" + courseId), operator)
                .andExpect(status().isNotFound());
    }

    @Test
    void endpointsRequireMatchingPermissions() throws Exception {
        long courseId = support.insertCourse(stageA, unique("课程"), "ENABLED");
        String viewer =
                adminAccounts.newUserWithRole(
                        "只读", adminAccounts.createRole(unique("角色"), "course:view"));
        String noCourse =
                adminAccounts.newUserWithRole(
                        "无课程权限", adminAccounts.createRole(unique("角色"), "subject:view"));

        support.perform(get("/api/admin/courses"), noCourse)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        support.perform(get("/api/admin/courses/" + courseId), noCourse)
                .andExpect(status().isForbidden());
        support.perform(get("/api/admin/courses"), viewer).andExpect(status().isOk());
        support.perform(post("/api/admin/courses"), viewer, createBody(unique("课程")))
                .andExpect(status().isForbidden());
        support.perform(
                        put("/api/admin/courses/" + courseId),
                        viewer,
                        Map.of("subjectStageId", stageA, "name", unique("课程")))
                .andExpect(status().isForbidden());
        support.perform(statusRequest(courseId), viewer, Map.of("status", "DISABLED"))
                .andExpect(status().isForbidden());
        support.perform(
                        put("/api/admin/subject-stages/" + stageA + "/courses/order"),
                        viewer,
                        Map.of("ids", List.of(courseId)))
                .andExpect(status().isForbidden());
        support.perform(delete("/api/admin/courses/" + courseId), viewer)
                .andExpect(status().isForbidden());
        support.perform(get("/api/admin/courses"), null).andExpect(status().isUnauthorized());

        assertThat(courseExists(courseId)).isTrue();
        assertThat(statusOf(courseId)).isEqualTo("ENABLED");
        // 缺少权限点的 403 不记操作日志
        assertThat(support.logsOf("COURSE", courseId)).isEmpty();
    }

    private Map<String, Object> createBody(String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("subjectStageId", stageA);
        body.put("name", name);
        body.put("status", "ENABLED");
        return body;
    }

    private static Map<String, Object> with(Map<String, Object> base, String key, Object value) {
        Map<String, Object> copy = new HashMap<>(base);
        copy.put(key, value);
        return copy;
    }

    private void assertValidationFailed(Map<String, Object> body) throws Exception {
        support.perform(post("/api/admin/courses"), operator, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private List<Long> listIds(Map<String, String> params) throws Exception {
        var request = get("/api/admin/courses").param("pageSize", "100");
        params.forEach(request::param);
        return ids(
                support.data(support.perform(request, operator).andExpect(status().isOk()))
                        .get("items"));
    }

    private static List<Long> ids(JsonNode items) {
        List<Long> ids = new ArrayList<>();
        items.forEach(item -> ids.add(item.get("courseId").asLong()));
        return ids;
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
            statusRequest(long courseId) {
        return patch("/api/admin/courses/" + courseId + "/status");
    }

    private boolean courseExists(long courseId) {
        return jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM course WHERE id = ?)", Boolean.class, courseId);
    }

    private int sortOrderOf(long courseId) {
        return jdbc.queryForObject(
                "SELECT sort_order FROM course WHERE id = ?", Integer.class, courseId);
    }

    private String nameOf(long courseId) {
        return jdbc.queryForObject("SELECT name FROM course WHERE id = ?", String.class, courseId);
    }

    private String statusOf(long courseId) {
        return jdbc.queryForObject(
                "SELECT status FROM course WHERE id = ?", String.class, courseId);
    }
}

package com.zhiduoxing.modules.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 课程库测试的数据准备与请求工具：学科、阶段、课程、课时直接写库；路线引用和学员学习记录也在这里插入（本期不做这两个功能）。 */
@Component
class CatalogTestSupport {

    private final JdbcTemplate jdbc;
    private final MockMvc mockMvc;
    private final ObjectMapper objectMapper;

    CatalogTestSupport(JdbcTemplate jdbc, MockMvc mockMvc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.mockMvc = mockMvc;
        this.objectMapper = objectMapper;
    }

    static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    long insertSubject(String name) {
        return jdbc.queryForObject(
                "INSERT INTO subject (name, sort_order, status)"
                        + " SELECT ?, COALESCE(max(sort_order), 0) + 1, 'ENABLED' FROM subject RETURNING id",
                Long.class,
                name);
    }

    long insertStage(long subjectId, String name) {
        return jdbc.queryForObject(
                "INSERT INTO subject_stage (subject_id, name, sort_order)"
                        + " SELECT ?, ?, COALESCE(max(sort_order), 0) + 1 FROM subject_stage"
                        + " WHERE subject_id = ? RETURNING id",
                Long.class,
                subjectId,
                name,
                subjectId);
    }

    /** 按名称取学科阶段，不存在时新建（导入用例依赖固定名称）。 */
    long ensureStage(String subjectName, String stageName) {
        jdbc.update(
                "INSERT INTO subject (name, sort_order, status)"
                        + " SELECT ?, COALESCE(max(sort_order), 0) + 1, 'ENABLED' FROM subject"
                        + " ON CONFLICT (name) DO NOTHING",
                subjectName);
        long subjectId =
                jdbc.queryForObject(
                        "SELECT id FROM subject WHERE name = ?", Long.class, subjectName);
        List<Long> existing =
                jdbc.queryForList(
                        "SELECT id FROM subject_stage WHERE subject_id = ? AND name = ?",
                        Long.class,
                        subjectId,
                        stageName);
        return existing.isEmpty() ? insertStage(subjectId, stageName) : existing.getFirst();
    }

    long insertCourse(long stageId, String name, String status) {
        return jdbc.queryForObject(
                "INSERT INTO course (subject_stage_id, name, sort_order, status)"
                        + " SELECT ?, ?, COALESCE(max(sort_order), 0) + 1, ? FROM course"
                        + " WHERE subject_stage_id = ? RETURNING id",
                Long.class,
                stageId,
                name,
                status,
                stageId);
    }

    long insertLesson(long courseId, String name) {
        return jdbc.queryForObject(
                "INSERT INTO lesson (course_id, name, bvid, sort_order)"
                        + " SELECT ?, ?, 'BV1Xh4y1R7mK', COALESCE(max(sort_order), 0) + 1 FROM lesson"
                        + " WHERE course_id = ? RETURNING id",
                Long.class,
                courseId,
                name,
                courseId);
    }

    /** 建一条路线并在它的一个阶段里引用这门课程，返回路线 ID。 */
    long insertRouteReferencing(long courseId) {
        long routeId =
                jdbc.queryForObject(
                        "INSERT INTO learning_route (name, sort_order, status)"
                                + " VALUES (?, 1, 'ENABLED') RETURNING id",
                        Long.class,
                        unique("路线"));
        long routeStageId =
                jdbc.queryForObject(
                        "INSERT INTO route_stage (route_id, name, sort_order) VALUES (?, '阶段一', 1)"
                                + " RETURNING id",
                        Long.class,
                        routeId);
        jdbc.update(
                "INSERT INTO route_stage_course (route_id, route_stage_id, course_id, sort_order)"
                        + " VALUES (?, ?, ?, 1)",
                routeId,
                routeStageId,
                courseId);
        return routeId;
    }

    long insertStudent() {
        return jdbc.queryForObject(
                "INSERT INTO student (email, password_hash, nickname) VALUES (?, 'x', '小明')"
                        + " RETURNING id",
                Long.class,
                "s" + UUID.randomUUID().toString().substring(0, 12) + "@example.com");
    }

    void insertFootprint(long lessonId) {
        jdbc.update(
                "INSERT INTO lesson_footprint (student_id, lesson_id, click_count, last_clicked_at)"
                        + " VALUES (?, ?, 1, now())",
                insertStudent(),
                lessonId);
    }

    void insertCompletion(long lessonId) {
        jdbc.update(
                "INSERT INTO lesson_completion (student_id, lesson_id) VALUES (?, ?)",
                insertStudent(),
                lessonId);
    }

    List<Map<String, Object>> logsOf(String targetType, long targetId) {
        return jdbc.queryForList(
                "SELECT module, operation_type, target_desc, result, result_message, detail::text AS detail"
                        + " FROM sys_operation_log WHERE target_type = ? AND target_id = ? ORDER BY id",
                targetType,
                targetId);
    }

    /** 不带对象 ID 的日志（排序、导入），按描述查找。 */
    List<Map<String, Object>> logsByDesc(String targetType, String targetDesc) {
        return jdbc.queryForList(
                "SELECT module, operation_type, target_desc, result, result_message, detail::text AS detail"
                        + " FROM sys_operation_log WHERE target_type = ? AND target_id IS NULL"
                        + " AND target_desc = ? ORDER BY id",
                targetType,
                targetDesc);
    }

    ResultActions perform(MockHttpServletRequestBuilder request, String bearer) throws Exception {
        return perform(request, bearer, null);
    }

    ResultActions perform(MockHttpServletRequestBuilder request, String bearer, Object body)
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

    JsonNode body(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    JsonNode data(ResultActions result) throws Exception {
        return body(result).get("data");
    }
}

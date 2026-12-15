package com.zhiduoxing.modules.catalog;

import static com.zhiduoxing.modules.catalog.CatalogTestSupport.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 课时维护（ADM-28–31）：视频解析、排序、删除限制、权限与日志。 */
@IntegrationTest
class LessonManagementTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private CatalogTestSupport support;

    private String operator;
    private long courseId;
    private String courseName;

    @BeforeEach
    void setUp() {
        operator =
                adminAccounts.newUserWithRole("陈静", adminAccounts.presetRoleId("CONTENT_OPERATOR"));
        long subjectId = support.insertSubject(unique("学科"));
        long stageId = support.insertStage(subjectId, "基础");
        courseName = unique("向量数据库实战");
        courseId = support.insertCourse(stageId, courseName, "ENABLED");
    }

    @Test
    void createParsesBvidOrUrlAndAppendsToCourse() throws Exception {
        long existing = support.insertLesson(courseId, "已有课时");

        long plain = createLesson("纯 BV 号", "BV1bSx56xEnJ", null);
        long fromUrl =
                createLesson(
                        "地址带分P",
                        "https://www.bilibili.com/video/BV1ZhWw6AE1V/?p=7&spm_id_from=333.788",
                        null);
        long overridden =
                createLesson("分P以填写为准", "https://www.bilibili.com/video/BV1ZhWw6AE1V?p=7", 2);

        assertThat(lesson(plain))
                .containsEntry("bvid", "BV1bSx56xEnJ")
                .containsEntry("page_no", null);
        assertThat(lesson(fromUrl))
                .containsEntry("bvid", "BV1ZhWw6AE1V")
                .containsEntry("page_no", 7);
        assertThat(lesson(overridden)).containsEntry("page_no", 2);
        assertThat(
                        jdbc.queryForList(
                                "SELECT id FROM lesson WHERE course_id = ? ORDER BY sort_order",
                                Long.class,
                                courseId))
                .containsExactly(existing, plain, fromUrl, overridden);
        assertThat(support.logsOf("LESSON", fromUrl))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("module")).isEqualTo("course");
                    assertThat(log.get("operation_type")).isEqualTo("CREATE");
                    assertThat(log.get("target_desc")).isEqualTo(courseName + " · 地址带分P");
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                });
    }

    @Test
    void createRejectsInvalidVideoAndFields() throws Exception {
        for (String video :
                List.of(
                        "BV123",
                        "https://b23.tv/AbCdEf",
                        "https://www.youtube.com/watch?v=x",
                        "https://www.bilibili.com/video/BV1ZhWw6AE1V?p=0")) {
            support.perform(post(lessonsPath()), operator, body("课时", video, null))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LESSON_VIDEO_INVALID"));
        }
        support.perform(post(lessonsPath()), operator, body("课时", "BV1bSx56xEnJ", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        support.perform(post(lessonsPath()), operator, body("课".repeat(101), "BV1bSx56xEnJ", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        support.perform(post(lessonsPath()), operator, body("课时", " ", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        support.perform(
                        post("/api/admin/courses/999999999/lessons"),
                        operator,
                        body("课时", "BV1bSx56xEnJ", null))
                .andExpect(status().isNotFound());
        assertThat(lessonCount()).isZero();

        // 课时名在课程内不要求唯一；长度上限 100
        createLesson("课".repeat(100), "BV1bSx56xEnJ", null);
        createLesson("课".repeat(100), "BV1bSx56xEnJ", null);
        assertThat(lessonCount()).isEqualTo(2);
    }

    @Test
    void updateChangesNameAndVideoAndLogs() throws Exception {
        long lessonId = support.insertLesson(courseId, "旧名称");
        jdbc.update("UPDATE lesson SET page_no = 5 WHERE id = ?", lessonId);

        support.perform(
                        put("/api/admin/lessons/" + lessonId),
                        operator,
                        body("新名称", "https://www.bilibili.com/video/BV1ZhWw6AE1V", null))
                .andExpect(status().isOk());

        assertThat(lesson(lessonId))
                .containsEntry("name", "新名称")
                .containsEntry("bvid", "BV1ZhWw6AE1V")
                .containsEntry("page_no", null);
        assertThat(support.logsOf("LESSON", lessonId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("operation_type")).isEqualTo("UPDATE");
                    assertThat(log.get("target_desc")).isEqualTo(courseName + " · 新名称");
                });
        support.perform(
                        put("/api/admin/lessons/" + lessonId),
                        operator,
                        body("新名称", "av170001", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LESSON_VIDEO_INVALID"));
        support.perform(
                        put("/api/admin/lessons/999999999"),
                        operator,
                        body("名称", "BV1bSx56xEnJ", null))
                .andExpect(status().isNotFound());
    }

    @Test
    void reorderRequiresAllLessonsOfCourseAndLogs() throws Exception {
        long a = support.insertLesson(courseId, "一");
        long b = support.insertLesson(courseId, "二");
        long c = support.insertLesson(courseId, "三");
        long otherCourse =
                support.insertLesson(
                        support.insertCourse(
                                jdbc.queryForObject(
                                        "SELECT subject_stage_id FROM course WHERE id = ?",
                                        Long.class,
                                        courseId),
                                unique("课程"),
                                "ENABLED"),
                        "别的课程");

        for (List<Long> ids :
                List.of(List.of(a, b), List.of(a, b, c, otherCourse), List.of(a, b, b))) {
            support.perform(put(lessonsPath() + "/order"), operator, Map.of("ids", ids))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ORDER_IDS_MISMATCH"));
        }
        support.perform(put(lessonsPath() + "/order"), operator, Map.of("ids", List.of(c, a, b)))
                .andExpect(status().isOk());

        assertThat(
                        jdbc.queryForList(
                                "SELECT id FROM lesson WHERE course_id = ? ORDER BY sort_order",
                                Long.class,
                                courseId))
                .containsExactly(c, a, b);
        assertThat(support.logsByDesc("LESSON", courseName + " · 课时排序"))
                .extracting(log -> log.get("result"))
                .containsExactly("SUCCESS");
    }

    @Test
    void deleteIsRejectedWhenLessonHasFootprintOrCompletion() throws Exception {
        long visited = support.insertLesson(courseId, "有足迹");
        long completed = support.insertLesson(courseId, "已学完");
        support.insertFootprint(visited);
        support.insertCompletion(completed);

        for (long lessonId : List.of(visited, completed)) {
            support.perform(delete("/api/admin/lessons/" + lessonId), operator)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("LESSON_HAS_LEARNING_RECORDS"));
            assertThat(support.logsOf("LESSON", lessonId))
                    .singleElement()
                    .satisfies(log -> assertThat(log.get("result")).isEqualTo("FAILURE"));
        }
        assertThat(lessonCount()).isEqualTo(2);
    }

    @Test
    void deleteRemovesLessonWithoutRecordsAndLogs() throws Exception {
        long lessonId = support.insertLesson(courseId, "待删除");

        support.perform(delete("/api/admin/lessons/" + lessonId), operator)
                .andExpect(status().isOk());

        assertThat(lessonCount()).isZero();
        assertThat(support.logsOf("LESSON", lessonId))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("operation_type")).isEqualTo("DELETE");
                    assertThat(log.get("target_desc")).isEqualTo(courseName + " · 待删除");
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                });
        support.perform(delete("/api/admin/lessons/" + lessonId), operator)
                .andExpect(status().isNotFound());
    }

    @Test
    void lessonWritesRequireCourseUpdate() throws Exception {
        long lessonId = support.insertLesson(courseId, "课时");
        String creatorOnly =
                adminAccounts.newUserWithRole(
                        "只能新增课程",
                        adminAccounts.createRole(
                                unique("角色"), "course:view", "course:create", "course:delete"));

        support.perform(post(lessonsPath()), creatorOnly, body("课时", "BV1bSx56xEnJ", null))
                .andExpect(status().isForbidden());
        support.perform(
                        put("/api/admin/lessons/" + lessonId),
                        creatorOnly,
                        body("改名", "BV1bSx56xEnJ", null))
                .andExpect(status().isForbidden());
        support.perform(
                        put(lessonsPath() + "/order"),
                        creatorOnly,
                        Map.of("ids", List.of(lessonId)))
                .andExpect(status().isForbidden());
        support.perform(delete("/api/admin/lessons/" + lessonId), creatorOnly)
                .andExpect(status().isForbidden());

        assertThat(lesson(lessonId)).containsEntry("name", "课时");
        assertThat(support.logsOf("LESSON", lessonId)).isEmpty();
    }

    private String lessonsPath() {
        return "/api/admin/courses/" + courseId + "/lessons";
    }

    private static Map<String, Object> body(String name, String video, Integer pageNo) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("video", video);
        body.put("pageNo", pageNo);
        return body;
    }

    private long createLesson(String name, String video, Integer pageNo) throws Exception {
        return support.data(
                        support.perform(post(lessonsPath()), operator, body(name, video, pageNo))
                                .andExpect(status().isCreated()))
                .get("lessonId")
                .asLong();
    }

    private Map<String, Object> lesson(long lessonId) {
        return jdbc.queryForMap("SELECT name, bvid, page_no FROM lesson WHERE id = ?", lessonId);
    }

    private int lessonCount() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM lesson WHERE course_id = ?", Integer.class, courseId);
    }
}

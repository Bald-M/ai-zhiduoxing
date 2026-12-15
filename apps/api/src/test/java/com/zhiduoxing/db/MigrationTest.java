package com.zhiduoxing.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zhiduoxing.testsupport.IntegrationTest;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 在 PostgreSQL 17 上执行 Flyway 迁移，并重跑数据库设计 7.3 的约束冒烟测试。 本类插入的数据只用于验证约束，ID 均为虚构值（无物理外键）。 */
@IntegrationTest
class MigrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String RAISE_EXCEPTION = "P0001";
    private static final String LONG_TEXT_1001 = "字".repeat(1001);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void migrationsCreateAllTablesWithoutForeignKeys() {
        assertThat(jdbc.queryForObject("SHOW server_version", String.class)).startsWith("17.");
        assertThat(
                        jdbc.queryForList(
                                "SELECT version FROM flyway_schema_history WHERE success ORDER BY"
                                        + " installed_rank",
                                String.class))
                .containsExactly("1", "2", "3");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM information_schema.tables WHERE table_schema"
                                        + " = 'public' AND table_type = 'BASE TABLE' AND"
                                        + " table_name <> 'flyway_schema_history'",
                                Integer.class))
                .isEqualTo(31);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM information_schema.table_constraints WHERE"
                                        + " constraint_type = 'FOREIGN KEY'",
                                Integer.class))
                .isZero();
    }

    @Test
    void seedDataMatchesApiDesign() {
        // V1 的 42 个权限点，加 V3 补充的 course:import
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_permission", Integer.class))
                .isEqualTo(43);
        assertThat(
                        jdbc.queryForList(
                                "SELECT r.code FROM sys_role_permission rp JOIN sys_role r ON r.id"
                                        + " = rp.role_id JOIN sys_permission p ON p.id ="
                                        + " rp.permission_id WHERE p.code = 'course:import'",
                                String.class))
                .containsExactly("CONTENT_OPERATOR");
        assertThat(jdbc.queryForList("SELECT code FROM sys_role ORDER BY id", String.class))
                .containsExactly(
                        "SUPER_ADMIN", "CONTENT_OPERATOR", "QUESTION_EDITOR", "STUDENT_OPERATOR");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_param", Integer.class))
                .isEqualTo(5);
    }

    @Test
    void initialSuperAdminIsCreatedFromEnvironment() {
        Map<String, Object> admin =
                jdbc.queryForMap(
                        "SELECT u.password_hash, u.status, r.code FROM sys_user u JOIN"
                                + " sys_user_role ur ON ur.user_id = u.id JOIN sys_role r ON r.id"
                                + " = ur.role_id WHERE u.username = 'test_admin'");

        assertThat(admin.get("status")).isEqualTo("ENABLED");
        assertThat(admin.get("code")).isEqualTo("SUPER_ADMIN");
        assertThat(passwordEncoder.matches("TestAdmin123", (String) admin.get("password_hash")))
                .isTrue();
    }

    @Test
    void validQuestionsAndAttemptsAreAccepted() {
        insertQuestion("'TRUE_FALSE'", "NULL", "'true'", "NULL", "NULL");
        insertQuestion(
                "'MULTIPLE_CHOICE'",
                "'[{\"key\":\"A\",\"content\":\"a\"},{\"key\":\"B\",\"content\":\"b\"}]'",
                "'[\"A\",\"B\"]'",
                "NULL",
                "NULL");
        insertQuestion("'SHORT_ANSWER'", "NULL", "NULL", "'参考答案'", "'[\"要点\"]'");
        jdbc.update(
                "INSERT INTO practice_attempt (student_id, question_id, source, progress_id,"
                        + " round_no, answer, is_correct, score, ai_comment) VALUES (1, 1, 'PRACTICE',"
                        + " 1, 1, to_jsonb('我的作答'::text), false, 40, '点评')");
        jdbc.update(
                "INSERT INTO practice_attempt (student_id, question_id, source, answer,"
                        + " is_correct) VALUES (1, 2, 'MISTAKE_REDO', '[\"A\",\"B\"]', true)");
    }

    @Test
    void constraintsRejectInvalidData() {
        List<String> invalidStatements =
                List.of(
                        // 多选题只有 1 个正确答案
                        questionSql(
                                "'MULTIPLE_CHOICE'",
                                "'[{\"key\":\"A\",\"content\":\"a\"}]'",
                                "'[\"A\"]'",
                                "NULL",
                                "NULL"),
                        // 简答题缺参考答案
                        questionSql("'SHORT_ANSWER'", "NULL", "NULL", "NULL", "'[\"要点\"]'"),
                        // 面试回答 1001 字
                        answerMessageSql(LONG_TEXT_1001),
                        // 空白回答
                        answerMessageSql("   "),
                        // 邮箱含大写
                        "INSERT INTO student (email, password_hash, nickname) VALUES"
                                + " ('Upper@example.com', 'x', 'n')",
                        // 追问轮数设为 3（允许 1–2）
                        "UPDATE sys_param SET param_value = 3 WHERE param_key ="
                                + " 'interview.max_follow_up_rounds'",
                        // 简答题作答 1001 字、空白作答
                        attemptSql(LONG_TEXT_1001),
                        attemptSql("  "));
        for (String sql : invalidStatements) {
            assertRejected(sql, CHECK_VIOLATION);
        }
    }

    @Test
    void uniqueConstraintsRejectDuplicates() {
        // 同一学员第二场进行中面试
        String session =
                "INSERT INTO interview_session (student_id, route_id, difficulty, status,"
                        + " question_count, planned_question_count, max_follow_up_rounds, started_at,"
                        + " resume_deadline_at) VALUES (900, 1, 2, 'IN_PROGRESS', 5, 5, 2, now(), now()"
                        + " + interval '24 hours')";
        jdbc.update(session);
        assertRejected(session, UNIQUE_VIOLATION);

        // "全部难度"（difficulty 为空）的练习范围重复
        String progress =
                "INSERT INTO practice_progress (student_id, subject_stage_id, difficulty,"
                        + " round_no) VALUES (900, 1, NULL, 1)";
        jdbc.update(progress);
        assertRejected(progress, UNIQUE_VIOLATION);

        // 同一路线重复引用课程
        String routeCourse =
                "INSERT INTO route_stage_course (route_id, route_stage_id, course_id, sort_order)"
                        + " VALUES (900, 1, 1, 1)";
        jdbc.update(routeCourse);
        assertRejected(routeCourse.replace("1, 1, 1)", "2, 1, 2)"), UNIQUE_VIOLATION);
    }

    @Test
    void operationLogIsAppendOnly() {
        jdbc.update(
                "INSERT INTO sys_operation_log (operator_name, module, operation_type, result)"
                        + " VALUES ('test_admin', 'sys_user', 'LOGIN', 'SUCCESS')");

        assertRejected("UPDATE sys_operation_log SET result = 'FAILURE'", RAISE_EXCEPTION);
        assertRejected("DELETE FROM sys_operation_log", RAISE_EXCEPTION);
        assertRejected("TRUNCATE sys_operation_log", RAISE_EXCEPTION);
    }

    /** 断言语句被数据库以指定 SQLSTATE 拒绝，避免 SQL 写错时误判为"被约束拒绝"。 */
    private void assertRejected(String sql, String expectedSqlState) {
        assertThatThrownBy(() -> jdbc.update(sql))
                .as("应被拒绝：%s", sql)
                .isInstanceOf(DataAccessException.class)
                .satisfies(ex -> assertThat(sqlState(ex)).as(sql).isEqualTo(expectedSqlState));
    }

    private static String sqlState(Throwable ex) {
        Throwable cause = ex;
        while (cause != null && !(cause instanceof SQLException)) {
            cause = cause.getCause();
        }
        return cause == null ? null : ((SQLException) cause).getSQLState();
    }

    private void insertQuestion(
            String type, String options, String correct, String reference, String points) {
        jdbc.update(questionSql(type, options, correct, reference, points));
    }

    private static String questionSql(
            String type, String options, String correct, String reference, String points) {
        return "INSERT INTO practice_question (subject_stage_id, question_type, difficulty, stem,"
                + " options, correct_answer, reference_answer, scoring_points, sort_order, status)"
                + " VALUES (1, "
                + type
                + ", 1, '题干', "
                + options
                + ", "
                + correct
                + ", "
                + reference
                + ", "
                + points
                + ", 1, 'ENABLED')";
    }

    private static String answerMessageSql(String content) {
        return "INSERT INTO interview_message (session_id, session_question_id, seq_no, round_no,"
                + " role, message_type, content) VALUES (1, 1, "
                + (content.length() + 1000)
                + ", 0, 'STUDENT', 'ANSWER', '"
                + content
                + "')";
    }

    private static String attemptSql(String answer) {
        return "INSERT INTO practice_attempt (student_id, question_id, source, progress_id,"
                + " round_no, answer, is_correct, score, ai_comment) VALUES (1, 3, 'PRACTICE', 1,"
                + " 1, to_jsonb('"
                + answer
                + "'::text), false, 0, '点评')";
    }
}

package com.zhiduoxing.modules.catalog;

import static com.zhiduoxing.modules.catalog.CatalogTestSupport.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.zhiduoxing.testsupport.AdminAccounts;
import com.zhiduoxing.testsupport.IntegrationTest;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** 课程导入（ADM-91、ADM-92）：模板、样例文件导入、逐行校验、文件级错误、权限与日志。 */
@IntegrationTest
class CourseImportTest {

    private static final Path SEED_DATA = Path.of("../../docs/seed-data");
    private static final List<String> HEADERS =
            List.of("学科", "学科阶段", "课程名称", "课程简介", "课时名称", "B站视频", "分P");
    private static final List<String> SAMPLE_SUBJECTS =
            List.of("AI应用与智能体开发", "AI大模型开发", "AI嵌入式_机器人开发", "AI测试", "AI视觉设计");
    private static final String SAMPLE_STAGE = "课程合集";
    private static final String XLSX =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AdminAccounts adminAccounts;
    @Autowired private CatalogTestSupport support;

    private String operator;
    private String subjectName;
    private long stageId;

    @BeforeEach
    void setUp() {
        operator =
                adminAccounts.newUserWithRole("陈静", adminAccounts.presetRoleId("CONTENT_OPERATOR"));
        subjectName = unique("学科");
        stageId = support.insertStage(support.insertSubject(subjectName), "基础");
    }

    @Test
    void templateHasHeaderRowAndInstructions() throws Exception {
        ResultActions result =
                support.perform(get("/api/admin/courses/import-template"), operator)
                        .andExpect(status().isOk())
                        .andExpect(header().string("Content-Type", XLSX))
                        .andExpect(
                                header().string(
                                                "Content-Disposition",
                                                org.hamcrest.Matchers.containsString(
                                                        "filename*=UTF-8''%E8%AF%BE%E7%A8%8B")));
        byte[] bytes = result.andReturn().getResponse().getContentAsByteArray();
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(workbook.getSheetName(0)).isEqualTo("课程导入");
            assertThat(workbook.getSheetName(1)).isEqualTo("填写说明");
            Row header = workbook.getSheetAt(0).getRow(0);
            List<String> names = new ArrayList<>();
            header.forEach(cell -> names.add(cell.getStringCellValue()));
            assertThat(names).isEqualTo(HEADERS);
            assertThat(workbook.getSheetAt(0).getLastRowNum()).isZero();
        }
        // 原样上传空模板：没有数据行
        importFile("课程导入模板.xlsx", bytes)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORT_FILE_INVALID"))
                .andExpect(jsonPath("$.message").value("文件中没有数据行"));
    }

    @Test
    void importsSampleFileAppendingCoursesToStagesAndLogs() throws Exception {
        Map<String, Long> stages = new LinkedHashMap<>();
        for (String subject : SAMPLE_SUBJECTS) {
            stages.put(subject, support.ensureStage(subject, SAMPLE_STAGE));
        }
        long stageOfLlm = stages.get("AI大模型开发");
        long existingInLlm = support.insertCourse(stageOfLlm, unique("已有课程"), "ENABLED");
        int existingSort = sortOrderOf(existingInLlm);
        byte[] bytes = Files.readAllBytes(SEED_DATA.resolve("课程导入示例.xlsx"));

        JsonNode result =
                support.data(importFile("课程导入示例.xlsx", bytes).andExpect(status().isCreated()));

        assertThat(result.get("importedCourseCount").asInt()).isEqualTo(22);
        assertThat(result.get("importedLessonCount").asInt()).isEqualTo(22);
        List<String[]> rows = readRows(bytes);
        assertThat(rows).hasSize(22);
        for (String[] row : rows) {
            Map<String, Object> course =
                    jdbc.queryForMap(
                            "SELECT id, subject_stage_id, status, description FROM course WHERE name = ?",
                            row[2]);
            assertThat(course.get("subject_stage_id")).isEqualTo(stages.get(row[0]));
            assertThat(course.get("status")).isEqualTo("ENABLED");
            assertThat(course.get("description")).isNull();
            assertThat(
                            jdbc.queryForMap(
                                    "SELECT name, bvid, page_no, sort_order FROM lesson WHERE course_id = ?",
                                    course.get("id")))
                    .containsEntry("name", row[4])
                    .containsEntry("bvid", row[5])
                    .containsEntry("page_no", null)
                    .containsEntry("sort_order", 1);
        }
        // 按文件顺序排在阶段最后
        List<String> llmNamesInFile =
                rows.stream().filter(row -> row[0].equals("AI大模型开发")).map(row -> row[2]).toList();
        List<String> llmNamesInDb =
                jdbc.queryForList(
                        "SELECT name FROM course WHERE subject_stage_id = ? AND sort_order > ?"
                                + " ORDER BY sort_order",
                        String.class,
                        stageOfLlm,
                        existingSort);
        assertThat(llmNamesInDb).containsExactlyElementsOf(llmNamesInFile);
        assertThat(support.logsByDesc("COURSE", "课程导入示例.xlsx（新增 22 门课程、22 个课时）"))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("module")).isEqualTo("course");
                    assertThat(log.get("operation_type")).isEqualTo("IMPORT");
                    assertThat(log.get("result")).isEqualTo("SUCCESS");
                });
    }

    @Test
    void sampleErrorFileReportsEveryFailedRowAndImportsNothing() throws Exception {
        support.ensureStage("AI测试", SAMPLE_STAGE);
        if (!courseExists("已存在的课程（导入校验）")) {
            support.insertCourse(
                    support.ensureStage("AI测试", SAMPLE_STAGE), "已存在的课程（导入校验）", "ENABLED");
        }
        long coursesBefore = courseCount();
        byte[] bytes = Files.readAllBytes(SEED_DATA.resolve("课程导入示例-含错误行.xlsx"));

        JsonNode body =
                support.body(
                        importFile("课程导入示例-含错误行.xlsx", bytes)
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.code").value("IMPORT_ROWS_INVALID")));

        Map<Integer, String> errors = new LinkedHashMap<>();
        body.get("errors")
                .forEach(item -> errors.put(item.get("row").asInt(), item.get("message").asText()));
        assertThat(errors.keySet()).containsExactly(3, 4, 5, 6, 7, 8, 9, 10, 11);
        assertThat(errors.get(3))
                .contains("学科「AI测试」下没有阶段「不存在的阶段」")
                .contains("同一课程的学科、学科阶段必须一致（与第 2 行不同）");
        assertThat(errors.get(4)).contains("下没有阶段「不存在的阶段」");
        assertThat(errors.get(5)).isEqualTo("学科只能填写一个");
        assertThat(errors.get(6)).isEqualTo("缺少课时名称");
        assertThat(errors.get(7)).contains("B站视频无法识别");
        assertThat(errors.get(8)).isEqualTo("分P必须是正整数");
        assertThat(errors.get(9)).isEqualTo("课程「已存在的课程（导入校验）」已存在");
        assertThat(errors.get(10)).isEqualTo("课程名称不能超过 100 字");
        assertThat(errors.get(11)).contains("课时行必须连续（首行为第 2 行）");
        assertThat(body.get("message").asText()).isEqualTo("有 9 行校验不通过，整份未导入");
        assertThat(courseCount()).isEqualTo(coursesBefore);
        assertThat(courseExists("导入校验课程甲")).isFalse();
        assertThat(support.logsByDesc("COURSE", "课程导入示例-含错误行.xlsx"))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.get("operation_type")).isEqualTo("IMPORT");
                    assertThat(log.get("result")).isEqualTo("FAILURE");
                    assertThat(log.get("result_message")).isEqualTo("有 9 行校验不通过，整份未导入");
                    assertThat(log.get("detail").toString())
                            .contains("failedRows")
                            .contains("\"row\": 11")
                            .contains("分P必须是正整数");
                });
    }

    @Test
    void mergesConsecutiveRowsOfSameCourseAndSkipsBlankRows() throws Exception {
        String merged = unique("合并课程");
        String single = unique("单课时课程");
        byte[] bytes =
                workbook(
                        List.of(
                                List.of(
                                        subjectName,
                                        "基础",
                                        merged,
                                        "第一行简介",
                                        "第一课",
                                        "https://www.bilibili.com/video/BV1ZhWw6AE1V/?p=3&spm_id_from=1",
                                        ""),
                                List.of(subjectName, "基础", merged, "", "第二课", "BV1bSx56xEnJ", 5),
                                List.of(
                                        subjectName,
                                        "基础",
                                        merged,
                                        "第一行简介",
                                        "第三课",
                                        "https://www.bilibili.com/video/BV1ZhWw6AE1V?p=3",
                                        4),
                                List.of("", "", "", "", "", "", ""),
                                List.of(
                                        " " + subjectName + " ",
                                        "基础",
                                        single,
                                        "",
                                        "唯一课时",
                                        "BV1bSx56xEnJ",
                                        "")));

        JsonNode result =
                support.data(
                        importFile(unique("合并") + ".xlsx", bytes).andExpect(status().isCreated()));

        assertThat(result.get("importedCourseCount").asInt()).isEqualTo(2);
        assertThat(result.get("importedLessonCount").asInt()).isEqualTo(4);
        long mergedId = courseIdOf(merged);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT description FROM course WHERE id = ?",
                                String.class,
                                mergedId))
                .isEqualTo("第一行简介");
        assertThat(
                        jdbc.queryForList(
                                "SELECT name || ':' || bvid || ':' || COALESCE(page_no::text, '-')"
                                        + " FROM lesson WHERE course_id = ? ORDER BY sort_order",
                                String.class,
                                mergedId))
                .containsExactly("第一课:BV1ZhWw6AE1V:3", "第二课:BV1bSx56xEnJ:5", "第三课:BV1ZhWw6AE1V:4");
        assertThat(sortOrderOf(courseIdOf(single))).isEqualTo(sortOrderOf(mergedId) + 1);
    }

    @Test
    void sameCourseRowsMustAgreeOnDescription() throws Exception {
        String name = unique("课程");
        byte[] bytes =
                workbook(
                        List.of(
                                List.of(subjectName, "基础", name, "简介甲", "第一课", "BV1bSx56xEnJ", ""),
                                List.of(
                                        subjectName,
                                        "基础",
                                        name,
                                        "简介乙",
                                        "第二课",
                                        "BV1bSx56xEnJ",
                                        "")));

        importFile(unique("简介") + ".xlsx", bytes)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].row").value(3))
                .andExpect(jsonPath("$.errors[0].message").value("同一课程的课程简介不一致，只需在第一行填写"));
        assertThat(courseExists(name)).isFalse();
    }

    @Test
    void nameTakenByExistingCourseIsRejected() throws Exception {
        String taken = unique("已有课程");
        support.insertCourse(stageId, taken, "DISABLED");
        String fresh = unique("新课程");
        byte[] bytes =
                workbook(
                        List.of(
                                List.of(subjectName, "基础", fresh, "", "第一课", "BV1bSx56xEnJ", ""),
                                List.of(subjectName, "基础", taken, "", "第一课", "BV1bSx56xEnJ", ""),
                                List.of(subjectName, "基础", taken, "", "第二课", "BV1bSx56xEnJ", "")));

        importFile(unique("重名") + ".xlsx", bytes)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORT_ROWS_INVALID"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].row").value(3))
                .andExpect(jsonPath("$.errors[0].message").value("课程「" + taken + "」已存在"));
        assertThat(courseExists(fresh)).isFalse();
    }

    @Test
    void rejectsFilesThatDoNotMatchTheTemplateAndLogsEachFailure() throws Exception {
        List<Object> validRow =
                List.of(subjectName, "基础", unique("课程"), "", "课时", "BV1bSx56xEnJ", "");
        List<List<Object>> overLimit = new ArrayList<>();
        for (int index = 0; index < 1001; index++) {
            overLimit.add(validRow);
        }
        Map<String, byte[]> cases = new LinkedHashMap<>();
        cases.put(unique("格式") + ".csv", "学科,学科阶段\n".getBytes());
        cases.put(unique("伪装") + ".xlsx", "not a zip file".getBytes());
        cases.put(
                unique("表头") + ".xlsx",
                workbook(List.of("学科", "课程名称", "学科阶段", "课程简介", "课时名称", "B站视频", "分P"), List.of()));
        cases.put(unique("多列") + ".xlsx", workbook(withExtra(HEADERS, "封面"), List.of()));
        cases.put(unique("空表") + ".xlsx", workbook(List.of()));
        cases.put(unique("超行") + ".xlsx", workbook(overLimit));
        Map<String, String> messages = new LinkedHashMap<>();

        for (Map.Entry<String, byte[]> entry : cases.entrySet()) {
            JsonNode body =
                    support.body(
                            importFile(entry.getKey(), entry.getValue())
                                    .andExpect(status().isBadRequest())
                                    .andExpect(jsonPath("$.code").value("IMPORT_FILE_INVALID")));
            messages.put(entry.getKey(), body.get("message").asText());
            assertThat(support.logsByDesc("COURSE", entry.getKey()))
                    .singleElement()
                    .satisfies(log -> {
                        assertThat(log.get("operation_type")).isEqualTo("IMPORT");
                        assertThat(log.get("result")).isEqualTo("FAILURE");
                    });
        }
        assertThat(messages.values())
                .containsExactly(
                        "只支持 .xlsx 文件，请使用下载的模板填写",
                        "文件无法解析，请使用下载的模板填写",
                        "表头与模板不符，应依次为：学科、学科阶段、课程名称、课程简介、课时名称、B站视频、分P",
                        "表头与模板不符，应依次为：学科、学科阶段、课程名称、课程简介、课时名称、B站视频、分P",
                        "文件中没有数据行",
                        "数据行超过 1000 行，请拆分后导入");
    }

    @Test
    void acceptsExactlyOneThousandRows() throws Exception {
        String name = unique("千行课程");
        List<List<Object>> rows = new ArrayList<>();
        for (int index = 1; index <= 1000; index++) {
            rows.add(
                    List.of(
                            subjectName,
                            "基础",
                            name,
                            "",
                            "第 " + index + " 课",
                            "BV1bSx56xEnJ",
                            index));
        }

        importFile(unique("千行") + ".xlsx", workbook(rows))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.importedCourseCount").value(1))
                .andExpect(jsonPath("$.data.importedLessonCount").value(1000));
    }

    @Test
    void rejectsFilesLargerThanFiveMegabytesAndLogs() throws Exception {
        String fileName = unique("过大") + ".xlsx";
        byte[] bytes = new byte[5 * 1024 * 1024 + 1];

        importFile(fileName, bytes)
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
        assertThat(support.logsByDesc("COURSE", fileName))
                .singleElement()
                .satisfies(log -> assertThat(log.get("result")).isEqualTo("FAILURE"));
    }

    @Test
    void importEndpointsRequireImportPermission() throws Exception {
        String editor =
                adminAccounts.newUserWithRole(
                        "无导入权限",
                        adminAccounts.createRole(
                                unique("角色"), "course:view", "course:create", "course:update"));
        String fileName = unique("无权限") + ".xlsx";

        support.perform(get("/api/admin/courses/import-template"), editor)
                .andExpect(status().isForbidden());
        support.perform(
                        multipart("/api/admin/courses/imports")
                                .file(
                                        new MockMultipartFile(
                                                "file", fileName, XLSX, workbook(List.of()))),
                        editor)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(support.logsByDesc("COURSE", fileName)).isEmpty();
    }

    private ResultActions importFile(String fileName, byte[] bytes) throws Exception {
        return support.perform(
                multipart("/api/admin/courses/imports")
                        .file(new MockMultipartFile("file", fileName, XLSX, bytes)),
                operator);
    }

    private static byte[] workbook(List<List<Object>> rows) throws Exception {
        return workbook(HEADERS, rows);
    }

    private static byte[] workbook(List<String> headers, List<List<Object>> rows) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("课程导入");
            Row header = sheet.createRow(0);
            for (int col = 0; col < headers.size(); col++) {
                header.createCell(col).setCellValue(headers.get(col));
            }
            for (int index = 0; index < rows.size(); index++) {
                Row row = sheet.createRow(index + 1);
                List<Object> values = rows.get(index);
                for (int col = 0; col < values.size(); col++) {
                    Object value = values.get(col);
                    if (value instanceof Number number) {
                        row.createCell(col).setCellValue(number.doubleValue());
                    } else if (!value.toString().isEmpty()) {
                        row.createCell(col).setCellValue(value.toString());
                    }
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private static List<String> withExtra(List<String> headers, String extra) {
        List<String> copy = new ArrayList<>(headers);
        copy.add(extra);
        return copy;
    }

    private static List<String[]> readRows(byte[] bytes) throws Exception {
        List<String[]> rows = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheetAt(0);
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                String[] values = new String[HEADERS.size()];
                for (int col = 0; col < values.length; col++) {
                    values[col] = formatter.formatCellValue(row.getCell(col)).strip();
                }
                rows.add(values);
            }
        }
        return rows;
    }

    private boolean courseExists(String name) {
        return jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM course WHERE name = ?)", Boolean.class, name);
    }

    private long courseIdOf(String name) {
        return jdbc.queryForObject("SELECT id FROM course WHERE name = ?", Long.class, name);
    }

    private long courseCount() {
        return jdbc.queryForObject("SELECT count(*) FROM course", Long.class);
    }

    private int sortOrderOf(long courseId) {
        return jdbc.queryForObject(
                "SELECT sort_order FROM course WHERE id = ?", Integer.class, courseId);
    }
}

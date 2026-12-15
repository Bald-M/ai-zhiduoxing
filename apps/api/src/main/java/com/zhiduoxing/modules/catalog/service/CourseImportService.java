package com.zhiduoxing.modules.catalog.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.response.ErrorItem;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.catalog.dto.CourseImportResult;
import com.zhiduoxing.modules.catalog.entity.Course;
import com.zhiduoxing.modules.catalog.entity.Lesson;
import com.zhiduoxing.modules.catalog.entity.Subject;
import com.zhiduoxing.modules.catalog.entity.SubjectStage;
import com.zhiduoxing.modules.catalog.mapper.CourseMapper;
import com.zhiduoxing.modules.catalog.mapper.LessonMapper;
import com.zhiduoxing.modules.catalog.mapper.SubjectMapper;
import com.zhiduoxing.modules.catalog.mapper.SubjectStageMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 课程 Excel 导入（API 设计 ADM-91、ADM-92）：一行一个课时，同名课程的连续行合并为一门课程。先在事务外解析并逐行校验， 有任一行不通过则整份不导入并返回全部失败行（已确认
 * A4）；全部通过后在一个事务里写入。
 */
@Service
public class CourseImportService {

    public static final String TEMPLATE_FILE_NAME = "课程导入模板.xlsx";

    static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    static final int MAX_DATA_ROWS = 1000;

    /**
     * 解压后单个 xlsx 部件的上限。1000 行模板的工作表 XML 只有几百 KB；POI 默认上限 4 GB， 一个 5 MB 的高压缩比文件可解压出数百 MB
     * 再整表载入内存，这里收紧以防压缩炸弹。
     */
    private static final long MAX_UNZIPPED_ENTRY_BYTES = 20L * 1024 * 1024;

    static {
        ZipSecureFile.setMaxEntrySize(MAX_UNZIPPED_ENTRY_BYTES);
    }

    private static final String SHEET_NAME = "课程导入";
    private static final List<String> HEADERS =
            List.of("学科", "学科阶段", "课程名称", "课程简介", "课时名称", "B站视频", "分P");
    private static final int COL_SUBJECT = 0;
    private static final int COL_STAGE = 1;
    private static final int COL_COURSE = 2;
    private static final int COL_DESCRIPTION = 3;
    private static final int COL_LESSON = 4;
    private static final int COL_VIDEO = 5;
    private static final int COL_PAGE_NO = 6;

    private static final int SUBJECT_NAME_MAX = 32;
    private static final int STAGE_NAME_MAX = 64;
    private static final int COURSE_NAME_MAX = 100;
    private static final int DESCRIPTION_MAX = 500;
    private static final int LESSON_NAME_MAX = 100;
    private static final Pattern MULTIPLE_SUBJECTS = Pattern.compile("[,，、;；]");
    private static final Pattern PAGE_NO = Pattern.compile("^[1-9][0-9]{0,8}$");

    private static final List<String> INSTRUCTIONS =
            List.of(
                    "填写说明",
                    "1. 在“课程导入”工作表中填写，一行一个课时；课程名称相同的行合并为一门课程，这些行必须连续，学科、学科阶段必须一致。",
                    "2. 学科、学科阶段：填写系统中已有的名称，按名称精确匹配，不会自动新建；一格只能填一个学科。",
                    "3. 课程名称：1–100 字，不能与系统中已有课程重名。",
                    "4. 课程简介：选填，不超过 500 字；同一课程多行时只需在第一行填写。",
                    "5. 课时名称：1–100 字。",
                    "6. B站视频：BV 号（如 BV1Xh4y1R7mK），或浏览器地址栏中的完整视频地址（如"
                            + " https://www.bilibili.com/video/BV1Xh4y1R7mK?p=7）；不支持 b23.tv 短链。",
                    "7. 分P：选填，正整数；不填且视频地址带 ?p=N 时取 N。",
                    "8. 只读取第一个工作表；文件不超过 5 MB、数据不超过 1000 行；有任一行不通过时整份不导入，并列出全部错误行。",
                    "9. 导入的课程状态为启用，排在所属阶段最后，课时按行的顺序排列。");

    private final CourseMapper courseMapper;
    private final LessonMapper lessonMapper;
    private final SubjectMapper subjectMapper;
    private final SubjectStageMapper subjectStageMapper;
    private final TransactionTemplate transactionTemplate;

    public CourseImportService(
            CourseMapper courseMapper,
            LessonMapper lessonMapper,
            SubjectMapper subjectMapper,
            SubjectStageMapper subjectStageMapper,
            TransactionTemplate transactionTemplate) {
        this.courseMapper = courseMapper;
        this.lessonMapper = lessonMapper;
        this.subjectMapper = subjectMapper;
        this.subjectStageMapper = subjectStageMapper;
        this.transactionTemplate = transactionTemplate;
    }

    /** ADM-91 导入模板：表头 + 填写说明。 */
    public byte[] template() {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = workbook.createCellStyle();
            XSSFFont bold = workbook.createFont();
            bold.setBold(true);
            headerStyle.setFont(bold);
            Sheet sheet = workbook.createSheet(SHEET_NAME);
            Row header = sheet.createRow(0);
            for (int col = 0; col < HEADERS.size(); col++) {
                Cell cell = header.createCell(col);
                cell.setCellValue(HEADERS.get(col));
                cell.setCellStyle(headerStyle);
                boolean wide = col == COL_COURSE || col == COL_LESSON || col == COL_VIDEO;
                sheet.setColumnWidth(col, (wide ? 40 : 16) * 256);
            }
            sheet.createFreezePane(0, 1);
            Sheet help = workbook.createSheet("填写说明");
            for (int index = 0; index < INSTRUCTIONS.size(); index++) {
                help.createRow(index).createCell(0).setCellValue(INSTRUCTIONS.get(index));
            }
            help.setColumnWidth(0, 120 * 256);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("生成课程导入模板失败", ex);
        }
    }

    /** ADM-92 导入；日志对象为文件名，成功时追加新增数量，失败时 detail 记录失败行。 */
    public CourseImportResult importFile(MultipartFile file) {
        String fileName = fileNameOf(file);
        AuditContext.setTarget(CourseService.LOG_TARGET_COURSE, null, fileName);
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new BizException(CommonErrorCode.FILE_TOO_LARGE, "文件超过 5 MB，请拆分后导入");
        }
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw invalidFile("只支持 .xlsx 文件，请使用下载的模板填写");
        }
        List<RowData> rows = readRows(file);
        List<CourseGroup> groups = validate(rows);
        int lessonCount = rows.size();
        transactionTemplate.executeWithoutResult(status -> insert(groups));
        AuditContext.setTarget(
                CourseService.LOG_TARGET_COURSE,
                null,
                fileName + "（新增 " + groups.size() + " 门课程、" + lessonCount + " 个课时）");
        AuditContext.setDetail(
                Map.of("importedCourseCount", groups.size(), "importedLessonCount", lessonCount));
        return new CourseImportResult(groups.size(), lessonCount);
    }

    /** 读取第一个工作表：校验表头，跳过全空行，限制数据行数。 */
    private List<RowData> readRows(MultipartFile file) {
        try (InputStream in = file.getInputStream();
                Workbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getSheetAt(0);
            // 公式单元格只取文件中缓存的结果，不在服务端计算公式（避免构造的公式长时间占用请求线程）
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            formatter.setUseCachedValuesForFormulaCells(true);
            if (!headerMatches(sheet.getRow(0), formatter)) {
                throw invalidFile("表头与模板不符，应依次为：" + String.join("、", HEADERS));
            }
            List<RowData> rows = new ArrayList<>();
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                if (row == null) {
                    continue;
                }
                String[] values = new String[HEADERS.size()];
                boolean blank = true;
                for (int col = 0; col < HEADERS.size(); col++) {
                    values[col] = text(row.getCell(col), formatter);
                    blank &= values[col].isEmpty();
                }
                if (blank) {
                    continue;
                }
                if (rows.size() == MAX_DATA_ROWS) {
                    throw invalidFile("数据行超过 " + MAX_DATA_ROWS + " 行，请拆分后导入");
                }
                rows.add(new RowData(index + 1, values));
            }
            if (rows.isEmpty()) {
                throw invalidFile("文件中没有数据行");
            }
            return rows;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            // 不是合法的 xlsx（含伪装扩展名、压缩包损坏、超出 POI 安全限制等）
            throw invalidFile("文件无法解析，请使用下载的模板填写");
        }
    }

    /** 逐行校验并按课程归组；有错误时抛出 IMPORT_ROWS_INVALID，并在日志 detail 中记录全部失败行。 */
    private List<CourseGroup> validate(List<RowData> rows) {
        Map<String, Map<String, Long>> stageIds = loadStageIds();
        Map<Integer, List<String>> errors = new TreeMap<>();
        Map<String, CourseGroup> groupsByName = new LinkedHashMap<>();
        String previousName = null;
        for (RowData row : rows) {
            List<String> messages = new ArrayList<>();
            Long stageId = validateStage(row, stageIds, messages);
            String courseName = row.value(COL_COURSE);
            boolean nameValid = require(courseName, "课程名称", COURSE_NAME_MAX, messages);
            String description = row.value(COL_DESCRIPTION);
            if (description.length() > DESCRIPTION_MAX) {
                messages.add("课程简介不能超过 " + DESCRIPTION_MAX + " 字");
            }
            require(row.value(COL_LESSON), "课时名称", LESSON_NAME_MAX, messages);
            BilibiliVideo.Parsed video = validateVideo(row, messages);
            if (nameValid) {
                CourseGroup group = groupsByName.get(courseName);
                if (group == null) {
                    group = new CourseGroup(courseName, row, stageId);
                    groupsByName.put(courseName, group);
                } else {
                    checkSameCourse(group, row, courseName.equals(previousName), messages);
                }
                if (group.description.isEmpty()) {
                    group.description = description;
                }
                if (video != null) {
                    group.lessons.add(new LessonData(row.value(COL_LESSON), video));
                }
            }
            previousName = courseName;
            if (!messages.isEmpty()) {
                errors.put(row.rowNo(), messages);
            }
        }
        if (!groupsByName.isEmpty()) {
            for (String existing : courseMapper.selectExistingNames(groupsByName.keySet())) {
                CourseGroup group = groupsByName.get(existing);
                errors.computeIfAbsent(group.firstRow.rowNo(), key -> new ArrayList<>())
                        .add("课程「" + existing + "」已存在");
            }
        }
        if (!errors.isEmpty()) {
            List<ErrorItem> items =
                    errors.entrySet().stream()
                            .map(entry ->
                                    ErrorItem.ofRow(
                                            entry.getKey(), String.join("；", entry.getValue())))
                            .toList();
            AuditContext.setDetail(
                    Map.of(
                            "failedRows",
                            items.stream()
                                    .map(item ->
                                            Map.of("row", item.row(), "message", item.message()))
                                    .toList()));
            throw BizException.withErrors(
                    CommonErrorCode.IMPORT_ROWS_INVALID,
                    "有 " + items.size() + " 行校验不通过，整份未导入",
                    items);
        }
        return List.copyOf(groupsByName.values());
    }

    /** 同一课程的行必须连续，学科、学科阶段一致，简介的非空值一致。 */
    private static void checkSameCourse(
            CourseGroup group, RowData row, boolean contiguous, List<String> messages) {
        int firstRowNo = group.firstRow.rowNo();
        if (!contiguous) {
            messages.add("课程「" + group.name + "」的课时行必须连续（首行为第 " + firstRowNo + " 行）");
        }
        if (!row.value(COL_SUBJECT).equals(group.firstRow.value(COL_SUBJECT))
                || !row.value(COL_STAGE).equals(group.firstRow.value(COL_STAGE))) {
            messages.add("同一课程的学科、学科阶段必须一致（与第 " + firstRowNo + " 行不同）");
        }
        String description = row.value(COL_DESCRIPTION);
        if (!description.isEmpty()
                && !group.description.isEmpty()
                && !description.equals(group.description)) {
            messages.add("同一课程的课程简介不一致，只需在第一行填写");
        }
    }

    private static Long validateStage(
            RowData row, Map<String, Map<String, Long>> stageIds, List<String> messages) {
        String subjectName = row.value(COL_SUBJECT);
        String stageName = row.value(COL_STAGE);
        boolean subjectValid = require(subjectName, "学科", SUBJECT_NAME_MAX, messages);
        if (subjectValid && MULTIPLE_SUBJECTS.matcher(subjectName).find()) {
            messages.add("学科只能填写一个");
            subjectValid = false;
        }
        boolean stageValid = require(stageName, "学科阶段", STAGE_NAME_MAX, messages);
        if (!subjectValid) {
            return null;
        }
        Map<String, Long> stages = stageIds.get(subjectName);
        if (stages == null) {
            messages.add("学科「" + subjectName + "」不存在");
            return null;
        }
        if (!stageValid) {
            return null;
        }
        Long stageId = stages.get(stageName);
        if (stageId == null) {
            messages.add("学科「" + subjectName + "」下没有阶段「" + stageName + "」");
        }
        return stageId;
    }

    private static BilibiliVideo.Parsed validateVideo(RowData row, List<String> messages) {
        String pageNoText = row.value(COL_PAGE_NO);
        Integer pageNo = null;
        if (!pageNoText.isEmpty()) {
            if (PAGE_NO.matcher(pageNoText).matches()) {
                pageNo = Integer.valueOf(pageNoText);
            } else {
                messages.add("分P必须是正整数");
            }
        }
        String videoText = row.value(COL_VIDEO);
        if (videoText.isEmpty()) {
            messages.add("缺少B站视频");
            return null;
        }
        BilibiliVideo.Parsed parsed = BilibiliVideo.parse(videoText).orElse(null);
        if (parsed == null) {
            messages.add("B站视频无法识别，请填写 BV 号或完整视频地址（不支持 b23.tv 短链）");
            return null;
        }
        return new BilibiliVideo.Parsed(parsed.bvid(), pageNo != null ? pageNo : parsed.pageNo());
    }

    /** 课程按文件顺序排在所属阶段最后，课时按行序；锁住涉及的阶段行，避免与删除阶段、并发新增课程交错。 */
    private void insert(List<CourseGroup> groups) {
        // 按 ID 升序一次锁住全部阶段，并发导入时加锁顺序一致，不会互相死锁
        Map<Long, Integer> nextSortOrder = new HashMap<>();
        groups.stream()
                .map(group -> group.stageId)
                .distinct()
                .sorted()
                .forEach(stageId -> {
                    if (subjectStageMapper.selectByIdForUpdate(stageId) == null) {
                        throw new BizException(CommonErrorCode.NOT_FOUND, "学科阶段已被删除，请重新导入");
                    }
                    nextSortOrder.put(stageId, courseMapper.selectMaxSortOrder(stageId) + 1);
                });
        for (CourseGroup group : groups) {
            int sortOrder = nextSortOrder.get(group.stageId);
            nextSortOrder.put(group.stageId, sortOrder + 1);
            Course course = new Course();
            course.setSubjectStageId(group.stageId);
            course.setName(group.name);
            course.setDescription(group.description.isEmpty() ? null : group.description);
            course.setStatus(Course.STATUS_ENABLED);
            course.setSortOrder(sortOrder);
            courseMapper.insert(course);
            int lessonSort = 1;
            for (LessonData data : group.lessons) {
                Lesson lesson = new Lesson();
                lesson.setCourseId(course.getId());
                lesson.setName(data.name());
                lesson.setBvid(data.video().bvid());
                lesson.setPageNo(data.video().pageNo());
                lesson.setSortOrder(lessonSort++);
                lessonMapper.insert(lesson);
            }
        }
    }

    /** 学科名 → 阶段名 → 阶段 ID，含停用学科；两次查询后在内存中归组。 */
    private Map<String, Map<String, Long>> loadStageIds() {
        Map<Long, String> subjectNames = new HashMap<>();
        Map<String, Map<String, Long>> result = new HashMap<>();
        for (Subject subject : subjectMapper.selectList(null)) {
            subjectNames.put(subject.getId(), subject.getName());
            result.put(subject.getName(), new HashMap<>());
        }
        for (SubjectStage stage :
                subjectStageMapper.selectList(Wrappers.<SubjectStage>lambdaQuery())) {
            String subjectName = subjectNames.get(stage.getSubjectId());
            if (subjectName != null) {
                result.get(subjectName).put(stage.getName(), stage.getId());
            }
        }
        return result;
    }

    private static boolean headerMatches(Row header, DataFormatter formatter) {
        if (header == null) {
            return false;
        }
        for (int col = 0; col < HEADERS.size(); col++) {
            if (!HEADERS.get(col).equals(text(header.getCell(col), formatter))) {
                return false;
            }
        }
        for (int col = HEADERS.size(); col < header.getLastCellNum(); col++) {
            if (!text(header.getCell(col), formatter).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 单元格显示值，去掉首尾空白；数字按显示格式取（如分P 填 2 得到 "2"）。 */
    private static String text(Cell cell, DataFormatter formatter) {
        return cell == null ? "" : formatter.formatCellValue(cell).strip();
    }

    /** 必填且不超过长度上限；通过返回 true。 */
    private static boolean require(
            String value, String label, int maxLength, List<String> messages) {
        if (value.isEmpty()) {
            messages.add("缺少" + label);
            return false;
        }
        if (value.length() > maxLength) {
            messages.add(label + "不能超过 " + maxLength + " 字");
            return false;
        }
        return true;
    }

    private static String fileNameOf(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "未命名文件";
        }
        // 部分浏览器会带上客户端路径
        return name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    }

    private static BizException invalidFile(String message) {
        return new BizException(CommonErrorCode.IMPORT_FILE_INVALID, message);
    }

    /** 一个数据行；rowNo 为 Excel 行号（表头为第 1 行）。 */
    private record RowData(int rowNo, String[] values) {
        String value(int col) {
            return values[col];
        }
    }

    private record LessonData(String name, BilibiliVideo.Parsed video) {}

    /** 一门待导入的课程：取首行的学科阶段，简介取第一个非空值。 */
    private static final class CourseGroup {
        final String name;
        final RowData firstRow;
        final Long stageId;
        final List<LessonData> lessons = new ArrayList<>();
        String description = "";

        CourseGroup(String name, RowData firstRow, Long stageId) {
            this.name = name;
            this.firstRow = firstRow;
            this.stageId = stageId;
        }
    }
}

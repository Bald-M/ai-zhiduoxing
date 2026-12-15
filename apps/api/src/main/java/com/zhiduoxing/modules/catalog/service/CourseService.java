package com.zhiduoxing.modules.catalog.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.response.ErrorItem;
import com.zhiduoxing.common.response.PageQuery;
import com.zhiduoxing.common.response.PageResult;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.catalog.dto.CourseCreateRequest;
import com.zhiduoxing.modules.catalog.dto.CourseDetailResponse;
import com.zhiduoxing.modules.catalog.dto.CourseListItem;
import com.zhiduoxing.modules.catalog.dto.CourseListSummary;
import com.zhiduoxing.modules.catalog.dto.CourseUpdateRequest;
import com.zhiduoxing.modules.catalog.dto.StageRef;
import com.zhiduoxing.modules.catalog.dto.VideoInfo;
import com.zhiduoxing.modules.catalog.entity.Course;
import com.zhiduoxing.modules.catalog.entity.Lesson;
import com.zhiduoxing.modules.catalog.entity.Subject;
import com.zhiduoxing.modules.catalog.entity.SubjectStage;
import com.zhiduoxing.modules.catalog.error.CourseErrorCode;
import com.zhiduoxing.modules.catalog.mapper.CourseMapper;
import com.zhiduoxing.modules.catalog.mapper.CourseMapper.CourseRow;
import com.zhiduoxing.modules.catalog.mapper.LessonMapper;
import com.zhiduoxing.modules.catalog.mapper.SubjectMapper;
import com.zhiduoxing.modules.catalog.mapper.SubjectStageMapper;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 课程管理（API 设计 5.4，ADM-21–27）。 */
@Service
public class CourseService {

    static final String LOG_TARGET_COURSE = "COURSE";

    private final CourseMapper courseMapper;
    private final LessonMapper lessonMapper;
    private final SubjectMapper subjectMapper;
    private final SubjectStageMapper subjectStageMapper;

    public CourseService(
            CourseMapper courseMapper,
            LessonMapper lessonMapper,
            SubjectMapper subjectMapper,
            SubjectStageMapper subjectStageMapper) {
        this.courseMapper = courseMapper;
        this.lessonMapper = lessonMapper;
        this.subjectMapper = subjectMapper;
        this.subjectStageMapper = subjectStageMapper;
    }

    /** summary.allCount 为全部课程数，不受筛选影响（原型 A04 标题）。 */
    public PageResult<CourseListItem> list(
            String keyword,
            Long subjectId,
            Long subjectStageId,
            String status,
            PageQuery pageQuery) {
        IPage<CourseRow> page =
                courseMapper.selectCoursePage(
                        Page.of(pageQuery.page(), pageQuery.pageSize()),
                        keyword == null || keyword.isEmpty() ? null : escapeLike(keyword),
                        subjectId,
                        subjectStageId,
                        status);
        List<CourseListItem> items =
                page.getRecords().stream()
                        .map(row ->
                                new CourseListItem(
                                        row.courseId(),
                                        row.name(),
                                        row.description(),
                                        stageRef(row),
                                        row.lessonCount(),
                                        row.referencedRouteCount(),
                                        row.status(),
                                        row.sortOrder()))
                        .toList();
        long allCount = courseMapper.selectCount(null);
        return new PageResult<>(
                items,
                page.getTotal(),
                pageQuery.page(),
                pageQuery.pageSize(),
                new CourseListSummary(allCount));
    }

    public CourseDetailResponse detail(long courseId) {
        CourseRow row = courseMapper.selectCourseRow(courseId);
        if (row == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND, "课程不存在");
        }
        List<CourseDetailResponse.LessonItem> lessons =
                lessonMapper.selectLessonRows(courseId).stream()
                        .map(lesson ->
                                new CourseDetailResponse.LessonItem(
                                        lesson.lessonId(),
                                        lesson.name(),
                                        VideoInfo.of(lesson.bvid(), lesson.pageNo()),
                                        lesson.sortOrder(),
                                        lesson.hasLearningRecords()))
                        .toList();
        List<CourseDetailResponse.RouteRef> routes =
                courseMapper.selectReferencedRoutes(courseId).stream()
                        .map(route ->
                                new CourseDetailResponse.RouteRef(
                                        route.routeId(), route.routeName()))
                        .toList();
        return new CourseDetailResponse(
                row.courseId(),
                row.name(),
                row.description(),
                stageRef(row),
                row.status(),
                lessons,
                routes);
    }

    /** 新课程排在所属阶段最后；锁住阶段行，避免与删除阶段并发。 */
    @Transactional
    public long create(CourseCreateRequest request) {
        AuditContext.setTarget(LOG_TARGET_COURSE, null, request.name());
        requireStageForUpdate(request.subjectStageId());
        ensureNameAvailable(request.name(), null);
        Course course = new Course();
        course.setSubjectStageId(request.subjectStageId());
        course.setName(request.name());
        course.setDescription(emptyToNull(request.description()));
        course.setStatus(request.status());
        course.setSortOrder(courseMapper.selectMaxSortOrder(request.subjectStageId()) + 1);
        courseMapper.insert(course);
        AuditContext.setTarget(LOG_TARGET_COURSE, course.getId(), course.getName());
        AuditContext.setDetail(Map.of("subjectStageId", request.subjectStageId()));
        return course.getId();
    }

    /** 更换阶段时课程排到新阶段最后，返回受影响（引用该课程）的路线数；未换阶段返回 0。 */
    @Transactional
    public int update(long courseId, CourseUpdateRequest request) {
        Course course = requireCourseForUpdate(courseId);
        AuditContext.setTarget(LOG_TARGET_COURSE, courseId, request.name());
        boolean stageChanged = !course.getSubjectStageId().equals(request.subjectStageId());
        if (stageChanged) {
            requireStageForUpdate(request.subjectStageId());
        }
        ensureNameAvailable(request.name(), courseId);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("oldName", course.getName());
        detail.put("newName", request.name());
        int affectedRouteCount = 0;
        if (stageChanged) {
            affectedRouteCount = courseMapper.countReferencingRoutes(courseId);
            detail.put("oldSubjectStageId", course.getSubjectStageId());
            detail.put("newSubjectStageId", request.subjectStageId());
            detail.put("affectedRouteCount", affectedRouteCount);
            course.setSubjectStageId(request.subjectStageId());
            course.setSortOrder(courseMapper.selectMaxSortOrder(request.subjectStageId()) + 1);
        }
        AuditContext.setDetail(detail);
        course.setName(request.name());
        course.setDescription(emptyToNull(request.description()));
        courseMapper.updateById(course);
        return affectedRouteCount;
    }

    /** 状态没有变化时直接成功、不记日志。 */
    @Transactional
    public void updateStatus(long courseId, String status) {
        AuditContext.setOperationType(
                Course.STATUS_DISABLED.equals(status)
                        ? OperationType.DISABLE
                        : OperationType.ENABLE);
        Course course = requireCourseForUpdate(courseId);
        AuditContext.setTarget(LOG_TARGET_COURSE, courseId, course.getName());
        if (status.equals(course.getStatus())) {
            AuditContext.setTargets(List.of());
            return;
        }
        course.setStatus(status);
        courseMapper.updateById(course);
    }

    /** 必须提交该阶段全部课程 ID 且不重复，按数组顺序从 1 开始重写 sort_order。 */
    @Transactional
    public void reorder(long subjectStageId, List<Long> ids) {
        AuditContext.setTarget(LOG_TARGET_COURSE, null, "课程排序");
        SubjectStage stage = subjectStageMapper.selectByIdForUpdate(subjectStageId);
        if (stage == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND, "学科阶段不存在");
        }
        Subject subject = subjectMapper.selectById(stage.getSubjectId());
        AuditContext.setTarget(
                LOG_TARGET_COURSE, null, subject.getName() + " · " + stage.getName() + " · 课程排序");
        List<Long> currentIds = courseMapper.selectIdsForUpdate(subjectStageId);
        if (!sameIdSet(ids, currentIds)) {
            throw new BizException(CommonErrorCode.ORDER_IDS_MISMATCH);
        }
        AuditContext.setDetail(Map.of("subjectStageId", subjectStageId, "ids", ids));
        for (int index = 0; index < ids.size(); index++) {
            courseMapper.updateSortOrder(ids.get(index), index + 1);
        }
    }

    /** 被路线引用、或其下课时有学习记录时不能删除，只能停用（功能模块 3.3，D2-a）；通过后同一事务删除课程及其课时。 */
    @Transactional
    public void delete(long courseId) {
        Course course = requireCourseForUpdate(courseId);
        AuditContext.setTarget(LOG_TARGET_COURSE, courseId, course.getName());
        int routeCount = courseMapper.countReferencingRoutes(courseId);
        if (routeCount > 0) {
            throw new BizException(
                    CourseErrorCode.COURSE_REFERENCED_BY_ROUTE,
                    "该课程被 " + routeCount + " 条学习路线引用，不能删除，只能停用");
        }
        if (courseMapper.hasLearningRecords(courseId)) {
            throw new BizException(CourseErrorCode.COURSE_HAS_LEARNING_RECORDS);
        }
        lessonMapper.delete(Wrappers.<Lesson>lambdaQuery().eq(Lesson::getCourseId, courseId));
        courseMapper.deleteById(courseId);
    }

    Course requireCourseForUpdate(long courseId) {
        Course course = courseMapper.selectByIdForUpdate(courseId);
        if (course == null) {
            AuditContext.setTarget(LOG_TARGET_COURSE, courseId, null);
            throw new BizException(CommonErrorCode.NOT_FOUND, "课程不存在");
        }
        return course;
    }

    static boolean sameIdSet(List<Long> ids, List<Long> currentIds) {
        return ids.size() == currentIds.size()
                && new HashSet<>(ids).size() == ids.size()
                && new HashSet<>(currentIds).equals(new HashSet<>(ids));
    }

    /** 所选学科阶段必须存在（API 设计 2.7：关联对象不存在返回 400）。 */
    private void requireStageForUpdate(long subjectStageId) {
        if (subjectStageMapper.selectByIdForUpdate(subjectStageId) == null) {
            throw BizException.validationFailed(
                    List.of(ErrorItem.ofField("subjectStageId", "学科阶段不存在")));
        }
    }

    private void ensureNameAvailable(String name, Long excludeCourseId) {
        boolean taken =
                courseMapper.exists(
                        Wrappers.<Course>lambdaQuery()
                                .eq(Course::getName, name)
                                .ne(excludeCourseId != null, Course::getId, excludeCourseId));
        if (taken) {
            throw new BizException(CourseErrorCode.COURSE_NAME_DUPLICATED);
        }
    }

    private static StageRef stageRef(CourseRow row) {
        return new StageRef(
                row.subjectId(),
                row.subjectName(),
                row.subjectStageId(),
                row.stageNo(),
                row.stageName());
    }

    private static String emptyToNull(String text) {
        return text == null || text.isEmpty() ? null : text;
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}

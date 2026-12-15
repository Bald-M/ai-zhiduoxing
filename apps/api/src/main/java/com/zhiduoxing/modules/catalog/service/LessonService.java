package com.zhiduoxing.modules.catalog.service;

import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.catalog.dto.LessonRequest;
import com.zhiduoxing.modules.catalog.entity.Course;
import com.zhiduoxing.modules.catalog.entity.Lesson;
import com.zhiduoxing.modules.catalog.error.CourseErrorCode;
import com.zhiduoxing.modules.catalog.mapper.LessonMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 课时管理（API 设计 5.4，ADM-28–31），写操作都归 course:update。课时不单独启停（Q6a）。各操作先锁所属课程行，与课程删除、换阶段串行。 */
@Service
public class LessonService {

    private static final String LOG_TARGET_LESSON = "LESSON";

    private final LessonMapper lessonMapper;
    private final CourseService courseService;

    public LessonService(LessonMapper lessonMapper, CourseService courseService) {
        this.lessonMapper = lessonMapper;
        this.courseService = courseService;
    }

    /** 新课时排在课程最后。 */
    @Transactional
    public long create(long courseId, LessonRequest request) {
        Course course = courseService.requireCourseForUpdate(courseId);
        AuditContext.setTarget(LOG_TARGET_LESSON, null, describe(course, request.name()));
        BilibiliVideo.Parsed video = resolveVideo(request);
        Lesson lesson = new Lesson();
        lesson.setCourseId(courseId);
        lesson.setName(request.name());
        lesson.setBvid(video.bvid());
        lesson.setPageNo(video.pageNo());
        lesson.setSortOrder(lessonMapper.selectMaxSortOrder(courseId) + 1);
        lessonMapper.insert(lesson);
        AuditContext.setTarget(
                LOG_TARGET_LESSON, lesson.getId(), describe(course, lesson.getName()));
        AuditContext.setDetail(videoDetail(courseId, video));
        return lesson.getId();
    }

    @Transactional
    public void update(long lessonId, LessonRequest request) {
        Course course = courseService.requireCourseForUpdate(requireLesson(lessonId).getCourseId());
        // 锁住课程后再读一次，期间课时可能已被删除
        Lesson lesson = requireLesson(lessonId);
        AuditContext.setTarget(LOG_TARGET_LESSON, lessonId, describe(course, request.name()));
        BilibiliVideo.Parsed video = resolveVideo(request);
        Map<String, Object> detail = videoDetail(course.getId(), video);
        detail.put("oldName", lesson.getName());
        detail.put("oldBvid", lesson.getBvid());
        detail.put("oldPageNo", lesson.getPageNo());
        AuditContext.setDetail(detail);
        lesson.setName(request.name());
        lesson.setBvid(video.bvid());
        lesson.setPageNo(video.pageNo());
        lessonMapper.updateById(lesson);
    }

    /** 必须提交该课程全部课时 ID 且不重复，按数组顺序从 1 开始重写 sort_order。 */
    @Transactional
    public void reorder(long courseId, List<Long> ids) {
        AuditContext.setTarget(LOG_TARGET_LESSON, null, "课时排序");
        Course course = courseService.requireCourseForUpdate(courseId);
        AuditContext.setTarget(LOG_TARGET_LESSON, null, course.getName() + " · 课时排序");
        if (!CourseService.sameIdSet(ids, lessonMapper.selectIds(courseId))) {
            throw new BizException(CommonErrorCode.ORDER_IDS_MISMATCH);
        }
        AuditContext.setDetail(Map.of("courseId", courseId, "ids", ids));
        for (int index = 0; index < ids.size(); index++) {
            lessonMapper.updateSortOrder(ids.get(index), index + 1);
        }
    }

    /** 有学员足迹或已学完记录时不能删除（需求 5.1）。 */
    @Transactional
    public void delete(long lessonId) {
        Course course = courseService.requireCourseForUpdate(requireLesson(lessonId).getCourseId());
        // 锁住课程后再读一次，期间课时可能已被删除
        Lesson lesson = requireLesson(lessonId);
        AuditContext.setTarget(LOG_TARGET_LESSON, lessonId, describe(course, lesson.getName()));
        if (lessonMapper.hasLearningRecords(lessonId)) {
            throw new BizException(CourseErrorCode.LESSON_HAS_LEARNING_RECORDS);
        }
        lessonMapper.deleteById(lessonId);
    }

    /** pageNo 优先；为空时取地址中的 ?p=N。 */
    private static BilibiliVideo.Parsed resolveVideo(LessonRequest request) {
        BilibiliVideo.Parsed parsed =
                BilibiliVideo.parse(request.video())
                        .orElseThrow(() -> new BizException(CourseErrorCode.LESSON_VIDEO_INVALID));
        Integer pageNo = request.pageNo() != null ? request.pageNo() : parsed.pageNo();
        return new BilibiliVideo.Parsed(parsed.bvid(), pageNo);
    }

    private Lesson requireLesson(long lessonId) {
        Lesson lesson = lessonMapper.selectById(lessonId);
        if (lesson == null) {
            AuditContext.setTarget(LOG_TARGET_LESSON, lessonId, null);
            throw new BizException(CommonErrorCode.NOT_FOUND, "课时不存在");
        }
        return lesson;
    }

    private static String describe(Course course, String lessonName) {
        return course.getName() + " · " + lessonName;
    }

    private static Map<String, Object> videoDetail(long courseId, BilibiliVideo.Parsed video) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("courseId", courseId);
        detail.put("bvid", video.bvid());
        detail.put("pageNo", video.pageNo());
        return detail;
    }
}

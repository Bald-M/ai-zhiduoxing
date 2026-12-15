package com.zhiduoxing.modules.catalog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zhiduoxing.modules.catalog.entity.Course;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CourseMapper extends BaseMapper<Course> {

    /** 课程及其学科阶段、课时数、被引用路线数；后两者在同一条 SQL 中按课程计数（走 course_id 索引），不逐门课程查询。 */
    String COURSE_ROW_SELECT =
            """
            SELECT c.id AS course_id, c.name, c.description, c.status, c.sort_order,
                s.id AS subject_id, s.name AS subject_name,
                st.id AS subject_stage_id, sn.stage_no, st.name AS stage_name,
                COALESCE(l.cnt, 0)::int AS lesson_count,
                COALESCE(r.cnt, 0)::int AS referenced_route_count
            FROM course c
            JOIN subject_stage st ON st.id = c.subject_stage_id
            JOIN subject s ON s.id = st.subject_id
            JOIN LATERAL (SELECT count(*)::int AS stage_no FROM subject_stage prev
                    WHERE prev.subject_id = st.subject_id
                        AND NOT (prev.sort_order, prev.id) > (st.sort_order, st.id)) sn ON true
            LEFT JOIN LATERAL (SELECT count(*) AS cnt FROM lesson WHERE course_id = c.id) l ON true
            LEFT JOIN LATERAL (SELECT count(*) AS cnt FROM route_stage_course WHERE course_id = c.id) r
                ON true
            """;

    /** 课程查询行，由 Service 组装为带 StageRef 的响应。 */
    record CourseRow(
            long courseId,
            String name,
            String description,
            String status,
            int sortOrder,
            long subjectId,
            String subjectName,
            long subjectStageId,
            int stageNo,
            String stageName,
            int lessonCount,
            int referencedRouteCount) {}

    /** 引用课程的路线。 */
    record RouteRefRow(long routeId, String routeName) {}

    /** keyword 已转义 LIKE 通配符；按学科、阶段、课程的 sort_order 排列（ADM-21）。 */
    @Select(
            "<script>"
                    + COURSE_ROW_SELECT
                    + """
                    <where>
                        <if test="keyword != null">AND c.name ILIKE '%' || #{keyword} || '%'</if>
                        <if test="subjectId != null">AND st.subject_id = #{subjectId}</if>
                        <if test="subjectStageId != null">AND c.subject_stage_id = #{subjectStageId}</if>
                        <if test="status != null">AND c.status = #{status}</if>
                    </where>
                    ORDER BY s.sort_order, s.id, st.sort_order, st.id, c.sort_order, c.id
                    </script>
                    """)
    IPage<CourseRow> selectCoursePage(
            IPage<CourseRow> page,
            @Param("keyword") String keyword,
            @Param("subjectId") Long subjectId,
            @Param("subjectStageId") Long subjectStageId,
            @Param("status") String status);

    @Select(COURSE_ROW_SELECT + " WHERE c.id = #{courseId}")
    CourseRow selectCourseRow(long courseId);

    /** 引用该课程的路线（同一路线内课程唯一，无需去重），按路线顺序。 */
    @Select(
            """
            SELECT r.id AS route_id, r.name AS route_name
            FROM route_stage_course rsc
            JOIN learning_route r ON r.id = rsc.route_id
            WHERE rsc.course_id = #{courseId}
            ORDER BY r.sort_order, r.id
            """)
    List<RouteRefRow> selectReferencedRoutes(long courseId);

    @Select("SELECT count(*)::int FROM route_stage_course WHERE course_id = #{courseId}")
    int countReferencingRoutes(long courseId);

    /** 其下任一课时有学员足迹或已学完记录（D2-a）。 */
    @Select(
            """
            SELECT EXISTS (SELECT 1 FROM lesson_footprint f JOIN lesson l ON l.id = f.lesson_id
                        WHERE l.course_id = #{courseId})
                OR EXISTS (SELECT 1 FROM lesson_completion c JOIN lesson l ON l.id = c.lesson_id
                        WHERE l.course_id = #{courseId})
            """)
    boolean hasLearningRecords(long courseId);

    /** 锁住课程行：串行化同一课程的编辑、启停、删除及其课时维护。 */
    @Select("SELECT * FROM course WHERE id = #{courseId} FOR UPDATE")
    Course selectByIdForUpdate(long courseId);

    @Select(
            "SELECT COALESCE(max(sort_order), 0) FROM course"
                    + " WHERE subject_stage_id = #{subjectStageId}")
    int selectMaxSortOrder(long subjectStageId);

    /** 锁住阶段下全部课程行再比对 ID 集合，避免排序时与新增、删除、换阶段并发。 */
    @Select(
            "SELECT id FROM course WHERE subject_stage_id = #{subjectStageId} ORDER BY id FOR UPDATE")
    List<Long> selectIdsForUpdate(long subjectStageId);

    @Update(
            "UPDATE course SET sort_order = #{sortOrder}, updated_at = now() WHERE id = #{courseId}")
    void updateSortOrder(@Param("courseId") long courseId, @Param("sortOrder") int sortOrder);

    /** 导入时一次查出已存在的课程名。 */
    @Select(
            """
            <script>
            SELECT name FROM course WHERE name IN
            <foreach collection="names" item="name" open="(" separator="," close=")">#{name}</foreach>
            </script>
            """)
    List<String> selectExistingNames(@Param("names") Collection<String> names);
}

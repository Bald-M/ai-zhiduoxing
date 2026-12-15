package com.zhiduoxing.modules.catalog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiduoxing.modules.catalog.entity.Lesson;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface LessonMapper extends BaseMapper<Lesson> {

    /** 课时查询行，hasLearningRecords 为是否有学员足迹或已学完记录。 */
    record LessonRow(
            long lessonId,
            String name,
            String bvid,
            Integer pageNo,
            int sortOrder,
            boolean hasLearningRecords) {}

    /** 一门课程的全部课时；学习记录用相关子查询在同一条 SQL 内判断（走 lesson_id 索引），不逐个课时查询。 */
    @Select(
            """
            SELECT l.id AS lesson_id, l.name, l.bvid, l.page_no, l.sort_order,
                (EXISTS (SELECT 1 FROM lesson_footprint f WHERE f.lesson_id = l.id)
                    OR EXISTS (SELECT 1 FROM lesson_completion c WHERE c.lesson_id = l.id))
                    AS has_learning_records
            FROM lesson l
            WHERE l.course_id = #{courseId}
            ORDER BY l.sort_order, l.id
            """)
    List<LessonRow> selectLessonRows(long courseId);

    @Select(
            """
            SELECT EXISTS (SELECT 1 FROM lesson_footprint WHERE lesson_id = #{lessonId})
                OR EXISTS (SELECT 1 FROM lesson_completion WHERE lesson_id = #{lessonId})
            """)
    boolean hasLearningRecords(long lessonId);

    @Select("SELECT COALESCE(max(sort_order), 0) FROM lesson WHERE course_id = #{courseId}")
    int selectMaxSortOrder(long courseId);

    @Select("SELECT id FROM lesson WHERE course_id = #{courseId} ORDER BY id")
    List<Long> selectIds(long courseId);

    @Update(
            "UPDATE lesson SET sort_order = #{sortOrder}, updated_at = now() WHERE id = #{lessonId}")
    void updateSortOrder(@Param("lessonId") long lessonId, @Param("sortOrder") int sortOrder);
}

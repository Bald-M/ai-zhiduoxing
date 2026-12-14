package com.zhiduoxing.modules.catalog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiduoxing.modules.catalog.dto.SubjectStageListItem;
import com.zhiduoxing.modules.catalog.dto.SubjectStageOptionRow;
import com.zhiduoxing.modules.catalog.dto.SubjectStageUsage;
import com.zhiduoxing.modules.catalog.entity.SubjectStage;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SubjectStageMapper extends BaseMapper<SubjectStage> {

    /**
     * 一个学科的全部阶段；三类数量只统计本学科的阶段，各按阶段分组聚合一次，避免逐个阶段查询。数量含停用的课程和题目，与删除判断口径一致。阶段序号按 sort_order 派生，从 1 开始。
     */
    @Select(
            """
            WITH st AS (SELECT id, name, sort_order FROM subject_stage
                    WHERE subject_id = #{subjectId})
            SELECT st.id AS subject_stage_id,
                row_number() OVER (ORDER BY st.sort_order, st.id)::int AS stage_no,
                st.name, st.sort_order,
                COALESCE(c.cnt, 0)::int AS course_count,
                COALESCE(pq.cnt, 0)::int AS practice_question_count,
                COALESCE(iq.cnt, 0)::int AS interview_question_count
            FROM st
            LEFT JOIN (SELECT subject_stage_id, count(*) AS cnt FROM course
                    WHERE subject_stage_id IN (SELECT id FROM st)
                    GROUP BY subject_stage_id) c ON c.subject_stage_id = st.id
            LEFT JOIN (SELECT subject_stage_id, count(*) AS cnt FROM practice_question
                    WHERE subject_stage_id IN (SELECT id FROM st)
                    GROUP BY subject_stage_id) pq ON pq.subject_stage_id = st.id
            LEFT JOIN (SELECT subject_stage_id, count(*) AS cnt FROM interview_question
                    WHERE subject_stage_id IN (SELECT id FROM st)
                    GROUP BY subject_stage_id) iq ON iq.subject_stage_id = st.id
            ORDER BY st.sort_order, st.id
            """)
    List<SubjectStageListItem> selectStageList(long subjectId);

    /** 全部学科阶段，按学科顺序、学科内顺序排列，附派生的阶段序号（ADM-86）。 */
    @Select(
            """
            SELECT st.subject_id, st.id AS subject_stage_id,
                row_number() OVER (PARTITION BY st.subject_id ORDER BY st.sort_order, st.id)::int
                    AS stage_no,
                st.name
            FROM subject_stage st
            ORDER BY st.subject_id, st.sort_order, st.id
            """)
    List<SubjectStageOptionRow> selectAllStageOptions();

    /** 删除前检查：阶段下的课程、刷题题目、面试题数量（含停用）。 */
    @Select(
            """
            SELECT (SELECT count(*) FROM course WHERE subject_stage_id = #{stageId})::int
                    AS course_count,
                (SELECT count(*) FROM practice_question WHERE subject_stage_id = #{stageId})::int
                    AS practice_question_count,
                (SELECT count(*) FROM interview_question WHERE subject_stage_id = #{stageId})::int
                    AS interview_question_count
            """)
    SubjectStageUsage selectUsage(long stageId);

    @Select("SELECT * FROM subject_stage WHERE id = #{stageId} FOR UPDATE")
    SubjectStage selectByIdForUpdate(long stageId);

    @Select(
            "SELECT COALESCE(max(sort_order), 0) FROM subject_stage WHERE subject_id = #{subjectId}")
    int selectMaxSortOrder(long subjectId);

    /** 锁住学科下全部阶段行再比对 ID 集合，避免排序时与删除并发。 */
    @Select("SELECT id FROM subject_stage WHERE subject_id = #{subjectId} ORDER BY id FOR UPDATE")
    List<Long> selectIdsForUpdate(long subjectId);

    @Update(
            "UPDATE subject_stage SET sort_order = #{sortOrder}, updated_at = now() WHERE id = #{stageId}")
    void updateSortOrder(@Param("stageId") long stageId, @Param("sortOrder") int sortOrder);
}

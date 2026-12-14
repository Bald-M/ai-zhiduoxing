package com.zhiduoxing.modules.catalog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiduoxing.modules.catalog.dto.SubjectListItem;
import com.zhiduoxing.modules.catalog.entity.Subject;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SubjectMapper extends BaseMapper<Subject> {

    /** 一次聚合出各学科的阶段数和课程数，避免逐个学科查询。 */
    @Select(
            """
            SELECT s.id AS subject_id, s.name, s.sort_order, s.status,
                (SELECT count(*) FROM subject_stage st WHERE st.subject_id = s.id)::int AS stage_count,
                (SELECT count(*) FROM course c JOIN subject_stage st ON st.id = c.subject_stage_id
                    WHERE st.subject_id = s.id)::int AS course_count
            FROM subject s
            ORDER BY s.sort_order, s.id
            """)
    List<SubjectListItem> selectSubjectList();

    @Select("SELECT COALESCE(max(sort_order), 0) FROM subject")
    int selectMaxSortOrder();

    /** 锁住学科行：串行化同一学科的启停、删除，以及后续新增阶段时的存在性检查。 */
    @Select("SELECT * FROM subject WHERE id = #{subjectId} FOR UPDATE")
    Subject selectByIdForUpdate(long subjectId);

    /** 锁住全部学科行再比对 ID 集合，避免排序时与删除并发。 */
    @Select("SELECT id FROM subject ORDER BY id FOR UPDATE")
    List<Long> selectAllIdsForUpdate();

    @Select("SELECT count(*) FROM subject_stage WHERE subject_id = #{subjectId}")
    int countStages(long subjectId);

    @Update(
            "UPDATE subject SET sort_order = #{sortOrder}, updated_at = now() WHERE id = #{subjectId}")
    void updateSortOrder(@Param("subjectId") long subjectId, @Param("sortOrder") int sortOrder);
}

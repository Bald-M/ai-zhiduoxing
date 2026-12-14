package com.zhiduoxing.modules.catalog.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.catalog.dto.SubjectOption;
import com.zhiduoxing.modules.catalog.dto.SubjectStageListItem;
import com.zhiduoxing.modules.catalog.dto.SubjectStageOptionRow;
import com.zhiduoxing.modules.catalog.dto.SubjectStageUsage;
import com.zhiduoxing.modules.catalog.entity.Subject;
import com.zhiduoxing.modules.catalog.entity.SubjectStage;
import com.zhiduoxing.modules.catalog.error.SubjectErrorCode;
import com.zhiduoxing.modules.catalog.mapper.SubjectMapper;
import com.zhiduoxing.modules.catalog.mapper.SubjectStageMapper;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 学科阶段管理（API 设计 5.3，ADM-16–20）与学科阶段选项（ADM-86）。阶段不单独启停（Q6a）。 */
@Service
public class SubjectStageService {

    private static final String LOG_TARGET_STAGE = "SUBJECT_STAGE";

    private final SubjectMapper subjectMapper;
    private final SubjectStageMapper subjectStageMapper;

    public SubjectStageService(SubjectMapper subjectMapper, SubjectStageMapper subjectStageMapper) {
        this.subjectMapper = subjectMapper;
        this.subjectStageMapper = subjectStageMapper;
    }

    public List<SubjectStageListItem> list(long subjectId) {
        if (subjectMapper.selectById(subjectId) == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND, "学科不存在");
        }
        return subjectStageMapper.selectStageList(subjectId);
    }

    /** 新阶段排在学科内最后；锁住学科行，避免与删除学科并发。 */
    @Transactional
    public long create(long subjectId, String name) {
        AuditContext.setTarget(LOG_TARGET_STAGE, null, name);
        requireSubjectForUpdate(subjectId);
        ensureNameAvailable(subjectId, name, null);
        SubjectStage stage = new SubjectStage();
        stage.setSubjectId(subjectId);
        stage.setName(name);
        stage.setSortOrder(subjectStageMapper.selectMaxSortOrder(subjectId) + 1);
        subjectStageMapper.insert(stage);
        AuditContext.setTarget(LOG_TARGET_STAGE, stage.getId(), name);
        AuditContext.setDetail(Map.of("subjectId", subjectId));
        return stage.getId();
    }

    /** 只改阶段名，不能移到其他学科。 */
    @Transactional
    public void rename(long stageId, String name) {
        SubjectStage stage = requireStageForUpdate(stageId);
        AuditContext.setTarget(LOG_TARGET_STAGE, stageId, name);
        ensureNameAvailable(stage.getSubjectId(), name, stageId);
        AuditContext.setDetail(
                Map.of(
                        "subjectId", stage.getSubjectId(),
                        "oldName", stage.getName(),
                        "newName", name));
        stage.setName(name);
        subjectStageMapper.updateById(stage);
    }

    /** 必须提交该学科全部阶段 ID 且不重复，按数组顺序从 1 开始重写 sort_order。 */
    @Transactional
    public void reorder(long subjectId, List<Long> ids) {
        AuditContext.setTarget(LOG_TARGET_STAGE, null, "学科阶段排序");
        Subject subject = requireSubjectForUpdate(subjectId);
        AuditContext.setTarget(LOG_TARGET_STAGE, null, subject.getName() + " · 学科阶段排序");
        List<Long> currentIds = subjectStageMapper.selectIdsForUpdate(subjectId);
        boolean sameSet =
                ids.size() == currentIds.size()
                        && new HashSet<>(ids).size() == ids.size()
                        && new HashSet<>(currentIds).equals(new HashSet<>(ids));
        if (!sameSet) {
            throw new BizException(CommonErrorCode.ORDER_IDS_MISMATCH);
        }
        AuditContext.setDetail(Map.of("subjectId", subjectId, "ids", ids));
        for (int index = 0; index < ids.size(); index++) {
            subjectStageMapper.updateSortOrder(ids.get(index), index + 1);
        }
    }

    /** 下面还有课程、刷题题目或面试题（含停用）时不能删除（功能模块 3.3，Q6）。 */
    @Transactional
    public void delete(long stageId) {
        SubjectStage stage = requireStageForUpdate(stageId);
        AuditContext.setTarget(LOG_TARGET_STAGE, stageId, stage.getName());
        SubjectStageUsage usage = subjectStageMapper.selectUsage(stageId);
        if (usage.inUse()) {
            throw new BizException(
                    SubjectErrorCode.SUBJECT_STAGE_IN_USE,
                    "该阶段下还有 "
                            + usage.courseCount()
                            + " 门课程、"
                            + usage.practiceQuestionCount()
                            + " 道刷题题目、"
                            + usage.interviewQuestionCount()
                            + " 道面试题，不能删除");
        }
        subjectStageMapper.deleteById(stageId);
    }

    /** ADM-86：全部学科（含停用）及其阶段，两次查询后在内存中归组。 */
    public List<SubjectOption> options() {
        Map<Long, List<SubjectOption.StageOption>> stagesBySubject =
                subjectStageMapper.selectAllStageOptions().stream()
                        .collect(
                                Collectors.groupingBy(
                                        SubjectStageOptionRow::subjectId,
                                        Collectors.mapping(
                                                row ->
                                                        new SubjectOption.StageOption(
                                                                row.subjectStageId(),
                                                                row.stageNo(),
                                                                row.name()),
                                                Collectors.toList())));
        return subjectMapper
                .selectList(
                        Wrappers.<Subject>lambdaQuery()
                                .orderByAsc(Subject::getSortOrder)
                                .orderByAsc(Subject::getId))
                .stream()
                .map(subject ->
                        new SubjectOption(
                                subject.getId(),
                                subject.getName(),
                                subject.getStatus(),
                                stagesBySubject.getOrDefault(subject.getId(), List.of())))
                .toList();
    }

    private Subject requireSubjectForUpdate(long subjectId) {
        Subject subject = subjectMapper.selectByIdForUpdate(subjectId);
        if (subject == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND, "学科不存在");
        }
        return subject;
    }

    private SubjectStage requireStageForUpdate(long stageId) {
        SubjectStage stage = subjectStageMapper.selectByIdForUpdate(stageId);
        if (stage == null) {
            AuditContext.setTarget(LOG_TARGET_STAGE, stageId, null);
            throw new BizException(CommonErrorCode.NOT_FOUND, "学科阶段不存在");
        }
        return stage;
    }

    private void ensureNameAvailable(long subjectId, String name, Long excludeStageId) {
        boolean taken =
                subjectStageMapper.exists(
                        Wrappers.<SubjectStage>lambdaQuery()
                                .eq(SubjectStage::getSubjectId, subjectId)
                                .eq(SubjectStage::getName, name)
                                .ne(excludeStageId != null, SubjectStage::getId, excludeStageId));
        if (taken) {
            throw new BizException(SubjectErrorCode.SUBJECT_STAGE_NAME_DUPLICATED);
        }
    }
}

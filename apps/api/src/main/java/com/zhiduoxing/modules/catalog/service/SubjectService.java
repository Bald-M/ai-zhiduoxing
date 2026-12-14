package com.zhiduoxing.modules.catalog.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.catalog.dto.SubjectCreateRequest;
import com.zhiduoxing.modules.catalog.dto.SubjectListItem;
import com.zhiduoxing.modules.catalog.entity.Subject;
import com.zhiduoxing.modules.catalog.error.SubjectErrorCode;
import com.zhiduoxing.modules.catalog.mapper.SubjectMapper;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 学科管理（API 设计 5.3，ADM-10–15）。 */
@Service
public class SubjectService {

    private static final String LOG_TARGET_SUBJECT = "SUBJECT";

    private final SubjectMapper subjectMapper;

    public SubjectService(SubjectMapper subjectMapper) {
        this.subjectMapper = subjectMapper;
    }

    public List<SubjectListItem> list() {
        return subjectMapper.selectSubjectList();
    }

    /** 新学科排在最后。 */
    @Transactional
    public long create(SubjectCreateRequest request) {
        AuditContext.setTarget(LOG_TARGET_SUBJECT, null, request.name());
        ensureNameAvailable(request.name(), null);
        Subject subject = new Subject();
        subject.setName(request.name());
        subject.setStatus(request.status());
        subject.setSortOrder(subjectMapper.selectMaxSortOrder() + 1);
        subjectMapper.insert(subject);
        AuditContext.setTarget(LOG_TARGET_SUBJECT, subject.getId(), subject.getName());
        return subject.getId();
    }

    @Transactional
    public void rename(long subjectId, String name) {
        Subject subject = requireSubjectForUpdate(subjectId);
        AuditContext.setTarget(LOG_TARGET_SUBJECT, subjectId, name);
        ensureNameAvailable(name, subjectId);
        AuditContext.setDetail(Map.of("oldName", subject.getName(), "newName", name));
        subject.setName(name);
        subjectMapper.updateById(subject);
    }

    /** 状态没有变化时直接成功、不记日志；停用不影响学员已有记录（需求 5.1）。 */
    @Transactional
    public void updateStatus(long subjectId, String status) {
        AuditContext.setOperationType(
                Subject.STATUS_DISABLED.equals(status)
                        ? OperationType.DISABLE
                        : OperationType.ENABLE);
        Subject subject = requireSubjectForUpdate(subjectId);
        AuditContext.setTarget(LOG_TARGET_SUBJECT, subjectId, subject.getName());
        if (status.equals(subject.getStatus())) {
            AuditContext.setTargets(List.of());
            return;
        }
        subject.setStatus(status);
        subjectMapper.updateById(subject);
    }

    /** 必须提交全部学科 ID 且不重复，按数组顺序从 1 开始重写 sort_order。 */
    @Transactional
    public void reorder(List<Long> ids) {
        AuditContext.setTarget(LOG_TARGET_SUBJECT, null, "学科排序");
        List<Long> currentIds = subjectMapper.selectAllIdsForUpdate();
        boolean sameSet =
                ids.size() == currentIds.size()
                        && new HashSet<>(ids).size() == ids.size()
                        && new HashSet<>(currentIds).equals(new HashSet<>(ids));
        if (!sameSet) {
            throw new BizException(CommonErrorCode.ORDER_IDS_MISMATCH);
        }
        AuditContext.setDetail(Map.of("ids", ids));
        for (int index = 0; index < ids.size(); index++) {
            subjectMapper.updateSortOrder(ids.get(index), index + 1);
        }
    }

    /** 下面还有学科阶段时不能删除，只能停用（功能模块 3.3，Q6）。 */
    @Transactional
    public void delete(long subjectId) {
        Subject subject = requireSubjectForUpdate(subjectId);
        AuditContext.setTarget(LOG_TARGET_SUBJECT, subjectId, subject.getName());
        int stageCount = subjectMapper.countStages(subjectId);
        if (stageCount > 0) {
            throw new BizException(
                    SubjectErrorCode.SUBJECT_HAS_STAGES,
                    "该学科下还有 " + stageCount + " 个学科阶段，不能删除，可改为停用");
        }
        subjectMapper.deleteById(subjectId);
    }

    private Subject requireSubjectForUpdate(long subjectId) {
        Subject subject = subjectMapper.selectByIdForUpdate(subjectId);
        if (subject == null) {
            AuditContext.setTarget(LOG_TARGET_SUBJECT, subjectId, null);
            throw new BizException(CommonErrorCode.NOT_FOUND, "学科不存在");
        }
        return subject;
    }

    private void ensureNameAvailable(String name, Long excludeSubjectId) {
        boolean taken =
                subjectMapper.exists(
                        Wrappers.<Subject>lambdaQuery()
                                .eq(Subject::getName, name)
                                .ne(excludeSubjectId != null, Subject::getId, excludeSubjectId));
        if (taken) {
            throw new BizException(SubjectErrorCode.SUBJECT_NAME_DUPLICATED);
        }
    }
}

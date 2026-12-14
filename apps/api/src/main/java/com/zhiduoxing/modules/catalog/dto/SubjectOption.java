package com.zhiduoxing.modules.catalog.dto;

import java.util.List;

/**
 * 学科及其阶段选项（ADM-86），含停用学科。
 *
 * @param subjectId 学科 ID
 * @param name 学科名
 * @param status ENABLED 启用、DISABLED 停用
 * @param stages 学科内按顺序排列的阶段
 */
public record SubjectOption(long subjectId, String name, String status, List<StageOption> stages) {

    /**
     * @param subjectStageId 学科阶段 ID
     * @param stageNo 派生：学科内序号，从 1 开始
     * @param name 阶段名
     */
    public record StageOption(long subjectStageId, int stageNo, String name) {}
}

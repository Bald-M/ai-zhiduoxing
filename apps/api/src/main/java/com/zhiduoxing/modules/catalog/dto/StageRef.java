package com.zhiduoxing.modules.catalog.dto;

/**
 * 学科阶段引用（API 设计 2.2），界面展示为"大模型 · 第 3 阶段"。
 *
 * @param subjectId 学科 ID
 * @param subjectName 学科名
 * @param subjectStageId 学科阶段 ID
 * @param stageNo 派生：阶段在学科内按 sort_order 的序号，从 1 开始
 * @param stageName 阶段名
 */
public record StageRef(
        long subjectId, String subjectName, long subjectStageId, int stageNo, String stageName) {}

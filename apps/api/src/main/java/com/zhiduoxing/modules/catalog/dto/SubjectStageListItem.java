package com.zhiduoxing.modules.catalog.dto;

/**
 * 学科阶段列表项（ADM-16）。
 *
 * @param subjectStageId 学科阶段 ID
 * @param stageNo 派生：学科内按 sort_order 的序号，从 1 开始
 * @param name 阶段名
 * @param sortOrder 学科内顺序
 * @param courseCount 派生：课程数，含停用课程
 * @param practiceQuestionCount 派生：刷题题目数，含停用题目
 * @param interviewQuestionCount 派生：面试题数，含停用题目
 */
public record SubjectStageListItem(
        long subjectStageId,
        int stageNo,
        String name,
        int sortOrder,
        int courseCount,
        int practiceQuestionCount,
        int interviewQuestionCount) {}

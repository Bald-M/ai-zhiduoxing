package com.zhiduoxing.modules.catalog.dto;

/** 学科阶段下的内容数量，用于删除检查（ADM-20）。 */
public record SubjectStageUsage(
        int courseCount, int practiceQuestionCount, int interviewQuestionCount) {

    public boolean inUse() {
        return courseCount > 0 || practiceQuestionCount > 0 || interviewQuestionCount > 0;
    }
}

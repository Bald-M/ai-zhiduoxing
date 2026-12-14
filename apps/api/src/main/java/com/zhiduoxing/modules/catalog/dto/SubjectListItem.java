package com.zhiduoxing.modules.catalog.dto;

/**
 * 学科列表项（ADM-10）。
 *
 * @param subjectId 学科 ID
 * @param name 学科名
 * @param sortOrder 展示顺序
 * @param status ENABLED 启用、DISABLED 停用
 * @param stageCount 派生：学科阶段数
 * @param courseCount 派生：其下各阶段的课程总数，含停用课程
 */
public record SubjectListItem(
        long subjectId,
        String name,
        int sortOrder,
        String status,
        int stageCount,
        int courseCount) {}

package com.zhiduoxing.modules.catalog.dto;

/** ADM-86 查询行：一个学科阶段及其所属学科。 */
public record SubjectStageOptionRow(
        long subjectId, long subjectStageId, int stageNo, String name) {}

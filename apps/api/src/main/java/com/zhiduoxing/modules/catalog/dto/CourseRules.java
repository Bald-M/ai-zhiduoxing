package com.zhiduoxing.modules.catalog.dto;

/** 课程与课时字段的校验规则（API 设计 2.7、5.4）。 */
final class CourseRules {

    static final int NAME_MAX_LENGTH = 100;
    static final int DESCRIPTION_MAX_LENGTH = 500;
    static final int LESSON_NAME_MAX_LENGTH = 100;
    static final int VIDEO_MAX_LENGTH = 500;
    static final int ORDER_IDS_MAX_SIZE = 500;
    static final String STATUS_PATTERN = "^(ENABLED|DISABLED)$";
    static final String STATUS_MESSAGE = "状态只能是 ENABLED 或 DISABLED";

    private CourseRules() {}
}

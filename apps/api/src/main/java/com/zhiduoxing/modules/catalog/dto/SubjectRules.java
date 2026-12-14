package com.zhiduoxing.modules.catalog.dto;

/** 学科字段的校验规则（API 设计 5.3）。 */
final class SubjectRules {

    static final int NAME_MAX_LENGTH = 32;
    static final String STATUS_PATTERN = "^(ENABLED|DISABLED)$";
    static final String STATUS_MESSAGE = "状态只能是 ENABLED 或 DISABLED";

    private SubjectRules() {}
}

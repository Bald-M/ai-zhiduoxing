package com.zhiduoxing.modules.catalog.error;

import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.error.UniqueConstraintErrorCodes;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 并发下应用层重名检查漏过时，按唯一约束返回业务错误码。 */
@Component
class CatalogUniqueConstraintErrorCodes implements UniqueConstraintErrorCodes {

    @Override
    public Map<String, ErrorCode> mappings() {
        return Map.of(
                "uk_subject_name", SubjectErrorCode.SUBJECT_NAME_DUPLICATED,
                "uk_subject_stage_name", SubjectErrorCode.SUBJECT_STAGE_NAME_DUPLICATED,
                "uk_course_name", CourseErrorCode.COURSE_NAME_DUPLICATED);
    }
}

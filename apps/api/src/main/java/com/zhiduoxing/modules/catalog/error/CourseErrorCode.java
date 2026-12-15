package com.zhiduoxing.modules.catalog.error;

import com.zhiduoxing.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 课程与课时管理错误码（API 设计 6.3）。 */
public enum CourseErrorCode implements ErrorCode {
    COURSE_NAME_DUPLICATED(HttpStatus.CONFLICT, "课程名已存在"),
    COURSE_REFERENCED_BY_ROUTE(HttpStatus.CONFLICT, "该课程被学习路线引用，不能删除，只能停用"),
    COURSE_HAS_LEARNING_RECORDS(HttpStatus.CONFLICT, "该课程下的课时已有学员学习记录，不能删除，只能停用"),
    LESSON_VIDEO_INVALID(HttpStatus.BAD_REQUEST, "无法识别 B 站视频，请填写 BV 号或浏览器地址栏中的完整视频地址"),
    LESSON_HAS_LEARNING_RECORDS(HttpStatus.CONFLICT, "该课时已有学员学习记录，不能删除");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    CourseErrorCode(HttpStatus httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }

    @Override
    public String defaultMessage() {
        return defaultMessage;
    }
}

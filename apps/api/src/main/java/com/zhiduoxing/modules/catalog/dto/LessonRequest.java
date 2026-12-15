package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增 / 编辑课时（ADM-28、ADM-29）。
 *
 * @param name 课时名，1–100 字，课程内不要求唯一
 * @param video BV 号或 B 站视频地址
 * @param pageNo 分 P，可空，≥ 1；为空且地址带 ?p=N 时取 N
 */
public record LessonRequest(
        @NotBlank @Size(max = CourseRules.LESSON_NAME_MAX_LENGTH) String name,
        @NotBlank @Size(max = CourseRules.VIDEO_MAX_LENGTH) String video,
        @Min(1) Integer pageNo) {}

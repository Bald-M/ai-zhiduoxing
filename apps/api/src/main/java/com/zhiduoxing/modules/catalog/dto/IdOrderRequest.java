package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 课程排序（ADM-26）、课时排序（ADM-30）。
 *
 * @param ids 该阶段全部课程 / 该课程全部课时的 ID，按新顺序排列，1–500 个
 */
public record IdOrderRequest(
        @NotNull @Size(min = 1, max = CourseRules.ORDER_IDS_MAX_SIZE) List<@NotNull Long> ids) {}

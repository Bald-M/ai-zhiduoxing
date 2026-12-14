package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 学科阶段排序（ADM-19）。
 *
 * @param ids 该学科全部阶段 ID，按新顺序排列
 */
public record SubjectStageOrderRequest(@NotNull List<@NotNull Long> ids) {}

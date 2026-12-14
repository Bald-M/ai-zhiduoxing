package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 学科排序（ADM-14）。
 *
 * @param ids 全部学科 ID，按新顺序排列
 */
public record SubjectOrderRequest(@NotNull List<@NotNull Long> ids) {}

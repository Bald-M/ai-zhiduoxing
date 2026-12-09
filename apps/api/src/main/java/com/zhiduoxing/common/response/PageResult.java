package com.zhiduoxing.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 分页响应（API 设计 2.6）。summary 只在列表页需要同时展示统计时出现。
 *
 * @param <T> 列表项类型
 */
public record PageResult<T>(
        List<T> items,
        long total,
        long page,
        long pageSize,
        @JsonInclude(JsonInclude.Include.NON_NULL) Object summary) {

    public static <T> PageResult<T> of(List<T> items, long total, long page, long pageSize) {
        return new PageResult<>(items, total, page, pageSize, null);
    }
}

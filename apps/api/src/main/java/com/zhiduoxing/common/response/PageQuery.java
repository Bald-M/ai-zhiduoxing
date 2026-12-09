package com.zhiduoxing.common.response;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 分页查询参数（API 设计 2.6）：页码从 1 开始，默认 1；每页默认 10 条，最大 100。
 *
 * @param page 页码
 * @param pageSize 每页条数
 */
public record PageQuery(@Min(1) Integer page, @Min(1) @Max(100) Integer pageSize) {

    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_PAGE_SIZE = 10;

    public PageQuery {
        page = page == null ? DEFAULT_PAGE : page;
        pageSize = pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
    }
}

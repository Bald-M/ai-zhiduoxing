package com.zhiduoxing.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 校验失败明细：字段错误填 field（如 options[1].content），Excel 导入错误填 row（行号）。
 *
 * @param field 字段路径
 * @param row Excel 行号
 * @param message 原因
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorItem(String field, Integer row, String message) {

    public static ErrorItem ofField(String field, String message) {
        return new ErrorItem(field, null, message);
    }

    public static ErrorItem ofRow(int row, String message) {
        return new ErrorItem(null, row, message);
    }
}

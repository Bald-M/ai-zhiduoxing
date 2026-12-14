package com.zhiduoxing.modules.sysparam.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 保存系统参数（ADM-84）：只提交修改过的参数。
 *
 * @param items 1–5 项，参数键不能重复
 */
public record SysParamUpdateRequest(
        @NotNull @Size(min = 1, max = 5) List<@NotNull @Valid Item> items) {

    /**
     * @param paramKey 参数键
     * @param paramValue 新值，必须为整数；用 BigDecimal 接收，避免 3.5 被 Jackson 静默截断为 3
     */
    public record Item(
            @NotBlank @Size(max = 64) String paramKey,
            @NotNull @Digits(integer = 9, fraction = 0, message = "必须为整数") BigDecimal paramValue) {}
}

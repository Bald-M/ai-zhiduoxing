package com.zhiduoxing.modules.sysparam.dto;

/**
 * 系统参数（ADM-83）。
 *
 * @param paramKey 参数键，如 interview.daily_limit
 * @param paramName 显示名
 * @param paramValue 当前值
 * @param unit 单位：道、轮、次/天、小时、%
 * @param minValue 允许的最小值
 * @param maxValue 允许的最大值
 * @param description 说明
 * @param group 派生：参数键前缀 interview → "AI 模拟面试"，practice → "刷题"
 */
public record SysParamItem(
        String paramKey,
        String paramName,
        int paramValue,
        String unit,
        int minValue,
        int maxValue,
        String description,
        String group) {}

package com.zhiduoxing.modules.iam.dto;

/**
 * 日志模块选项（ADM-89），取自权限点菜单。
 *
 * @param module 菜单编码，即日志的 module
 * @param name 菜单名称
 */
public record ModuleOption(String module, String name) {}

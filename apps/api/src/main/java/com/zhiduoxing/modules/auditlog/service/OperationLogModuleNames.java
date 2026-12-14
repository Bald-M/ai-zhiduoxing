package com.zhiduoxing.modules.auditlog.service;

import java.util.Map;

/** 日志模块（权限点 menu_code）到菜单名称的映射。菜单属于 M2，按依赖倒置由 M2 实现（架构 4.3），本模块不直接查权限点表。 */
public interface OperationLogModuleNames {

    /** menu_code → 菜单名称，按菜单顺序。 */
    Map<String, String> moduleNames();
}

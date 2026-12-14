package com.zhiduoxing.modules.iam.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysPermissionMapper {

    /** 一个权限点，字段与 sys_permission 对应。 */
    record PermissionRow(long id, String code, String menuCode, String menuName, String action) {}

    /** 全部权限点按 sort_order 排列：同一菜单的操作相邻，菜单按侧边菜单顺序。 */
    @Select("SELECT id, code, menu_code, menu_name, action FROM sys_permission ORDER BY sort_order")
    List<PermissionRow> selectAll();
}

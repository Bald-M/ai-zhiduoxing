package com.zhiduoxing.modules.iam.service;

import com.zhiduoxing.modules.auditlog.service.OperationLogModuleNames;
import com.zhiduoxing.modules.iam.dto.ModuleOption;
import com.zhiduoxing.modules.iam.dto.SysUserOption;
import com.zhiduoxing.modules.iam.mapper.SysPermissionMapper;
import com.zhiduoxing.modules.iam.mapper.SysPermissionMapper.PermissionRow;
import com.zhiduoxing.modules.iam.mapper.SysUserMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 后台下拉选项（API 设计 5.12，ADM-88、ADM-89），并为操作日志提供模块名称。 */
@Service
public class AdminOptionService implements OperationLogModuleNames {

    private final SysUserMapper sysUserMapper;
    private final SysPermissionMapper sysPermissionMapper;

    public AdminOptionService(
            SysUserMapper sysUserMapper, SysPermissionMapper sysPermissionMapper) {
        this.sysUserMapper = sysUserMapper;
        this.sysPermissionMapper = sysPermissionMapper;
    }

    /** 含已停用的用户：停用前的操作仍要能筛选。 */
    public List<SysUserOption> sysUserOptions() {
        return sysUserMapper.selectUserOptions();
    }

    public List<ModuleOption> moduleOptions() {
        return moduleNames().entrySet().stream()
                .map(entry -> new ModuleOption(entry.getKey(), entry.getValue()))
                .toList();
    }

    /** 权限点按菜单顺序排列，同一菜单的权限点相邻，取每个菜单一次。 */
    @Override
    public Map<String, String> moduleNames() {
        Map<String, String> names = new LinkedHashMap<>();
        for (PermissionRow row : sysPermissionMapper.selectAll()) {
            names.putIfAbsent(row.menuCode(), row.menuName());
        }
        return names;
    }
}

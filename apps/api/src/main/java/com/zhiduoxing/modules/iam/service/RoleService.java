package com.zhiduoxing.modules.iam.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.iam.dto.PermissionMenu;
import com.zhiduoxing.modules.iam.dto.RoleCreateRequest;
import com.zhiduoxing.modules.iam.dto.RoleDetailResponse;
import com.zhiduoxing.modules.iam.dto.RoleListItem;
import com.zhiduoxing.modules.iam.dto.RoleUpdateRequest;
import com.zhiduoxing.modules.iam.entity.SysRole;
import com.zhiduoxing.modules.iam.error.RoleErrorCode;
import com.zhiduoxing.modules.iam.mapper.SysPermissionMapper;
import com.zhiduoxing.modules.iam.mapper.SysPermissionMapper.PermissionRow;
import com.zhiduoxing.modules.iam.mapper.SysRoleMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 角色管理（API 设计 5.9，ADM-74–80）：只做菜单和操作级权限，不做数据权限。 */
@Service
public class RoleService {

    private static final String LOG_TARGET_ROLE = "ROLE";
    private static final String ACTION_VIEW = "VIEW";

    private final SysRoleMapper sysRoleMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final AdminSessionService adminSessionService;

    public RoleService(
            SysRoleMapper sysRoleMapper,
            SysPermissionMapper sysPermissionMapper,
            AdminSessionService adminSessionService) {
        this.sysRoleMapper = sysRoleMapper;
        this.sysPermissionMapper = sysPermissionMapper;
        this.adminSessionService = adminSessionService;
    }

    public List<RoleListItem> list() {
        return sysRoleMapper.selectRoleList();
    }

    public RoleDetailResponse detail(long roleId) {
        SysRole role = requireRole(roleId);
        List<Long> permissionIds =
                role.isSuperAdmin()
                        ? sysPermissionMapper.selectAll().stream().map(PermissionRow::id).toList()
                        : sysRoleMapper.selectPermissionIds(roleId);
        return new RoleDetailResponse(
                role.getId(),
                role.getCode(),
                role.getName(),
                role.getDescription(),
                role.getIsPreset(),
                permissionIds,
                sysRoleMapper.selectUsers(roleId));
    }

    /** 权限点矩阵：按菜单分组，菜单没有的操作不返回。 */
    public List<PermissionMenu> permissionMatrix() {
        Map<String, PermissionMenu> menus = new LinkedHashMap<>();
        for (PermissionRow row : sysPermissionMapper.selectAll()) {
            menus.computeIfAbsent(
                            row.menuCode(),
                            code -> new PermissionMenu(code, row.menuName(), new ArrayList<>()))
                    .actions()
                    .add(new PermissionMenu.Action(row.id(), row.code(), row.action()));
        }
        return List.copyOf(menus.values());
    }

    /** 新建的都是自定义角色；新角色还没有用户，不需要刷新会话。 */
    @Transactional
    public long create(RoleCreateRequest request) {
        AuditContext.setTarget(LOG_TARGET_ROLE, null, request.name());
        ensureNameAvailable(request.name(), null);
        Set<Long> permissionIds = withViewPermissions(request.permissionIds());

        SysRole role = new SysRole();
        role.setName(request.name());
        role.setDescription(emptyToNull(request.description()));
        role.setIsPreset(false);
        sysRoleMapper.insert(role);
        if (!permissionIds.isEmpty()) {
            sysRoleMapper.insertPermissions(role.getId(), permissionIds);
        }
        AuditContext.setTarget(LOG_TARGET_ROLE, role.getId(), role.getName());
        return role.getId();
    }

    /** 预置角色也可以改名称和说明，程序按 code 识别预置角色（已确认 A7）。会话只保存权限集合，角色名由 ADM-03 实时查库，因此改名不刷新会话。 */
    @Transactional
    public void update(long roleId, RoleUpdateRequest request) {
        SysRole role = requireRole(roleId);
        AuditContext.setTarget(LOG_TARGET_ROLE, roleId, request.name());
        ensureNameAvailable(request.name(), roleId);
        role.setName(request.name());
        role.setDescription(emptyToNull(request.description()));
        sysRoleMapper.updateById(role);
    }

    /** 整体替换角色的权限点，补齐"查看"（Q11），日志记录增加和移除的权限点，提交后刷新使用该角色的用户会话。 */
    @Transactional
    public void updatePermissions(long roleId, List<Long> requestedIds) {
        SysRole role = requireRoleForUpdate(roleId);
        AuditContext.setTarget(LOG_TARGET_ROLE, roleId, role.getName());
        if (role.isSuperAdmin()) {
            throw new BizException(RoleErrorCode.ROLE_SUPER_ADMIN_IMMUTABLE);
        }
        Set<Long> newIds = withViewPermissions(requestedIds);
        Set<Long> oldIds = new LinkedHashSet<>(sysRoleMapper.selectPermissionIds(roleId));

        sysRoleMapper.deletePermissions(roleId);
        if (!newIds.isEmpty()) {
            sysRoleMapper.insertPermissions(roleId, newIds);
        }
        Map<Long, String> codes = permissionCodes();
        AuditContext.setDetail(
                Map.of(
                        "added", codesOf(difference(newIds, oldIds), codes),
                        "removed", codesOf(difference(oldIds, newIds), codes)));
        adminSessionService.refreshPermissions(sysRoleMapper.selectUserIds(roleId));
    }

    /** 预置角色不能删；有用户使用（含已停用用户）时不能删，需先解除分配（D6）。 */
    @Transactional
    public void delete(long roleId) {
        SysRole role = requireRoleForUpdate(roleId);
        AuditContext.setTarget(LOG_TARGET_ROLE, roleId, role.getName());
        if (Boolean.TRUE.equals(role.getIsPreset())) {
            throw new BizException(RoleErrorCode.ROLE_PRESET_UNDELETABLE);
        }
        int userCount = sysRoleMapper.countUsers(roleId);
        if (userCount > 0) {
            throw new BizException(
                    RoleErrorCode.ROLE_IN_USE, "该角色有 " + userCount + " 位用户在使用，请先解除分配");
        }
        sysRoleMapper.deletePermissions(roleId);
        sysRoleMapper.deleteById(roleId);
    }

    private SysRole requireRole(long roleId) {
        return ensureFound(roleId, sysRoleMapper.selectById(roleId));
    }

    /** 加行锁读取角色：并发保存同一角色的权限时后者等待前者提交，避免删后插撞唯一约束。 */
    private SysRole requireRoleForUpdate(long roleId) {
        return ensureFound(roleId, sysRoleMapper.selectByIdForUpdate(roleId));
    }

    private static SysRole ensureFound(long roleId, SysRole role) {
        if (role == null) {
            AuditContext.setTarget(LOG_TARGET_ROLE, roleId, null);
            throw new BizException(CommonErrorCode.NOT_FOUND, "角色不存在");
        }
        return role;
    }

    private void ensureNameAvailable(String name, Long excludeRoleId) {
        boolean taken =
                sysRoleMapper.exists(
                        Wrappers.<SysRole>lambdaQuery()
                                .eq(SysRole::getName, name)
                                .ne(excludeRoleId != null, SysRole::getId, excludeRoleId));
        if (taken) {
            throw new BizException(RoleErrorCode.ROLE_NAME_DUPLICATED);
        }
    }

    /** 校验权限点存在，并为勾选了任一操作但缺少"查看"的菜单补上"查看"（Q11）。结果按权限点顺序排列。 */
    private Set<Long> withViewPermissions(Collection<Long> requestedIds) {
        List<PermissionRow> all = sysPermissionMapper.selectAll();
        Set<Long> requested = new LinkedHashSet<>(requestedIds);
        Set<Long> known = new LinkedHashSet<>();
        all.forEach(row -> known.add(row.id()));
        if (!known.containsAll(requested)) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "权限点不存在");
        }
        Set<String> menusWithAction = new LinkedHashSet<>();
        all.stream()
                .filter(row -> requested.contains(row.id()))
                .forEach(row -> menusWithAction.add(row.menuCode()));
        Set<Long> result = new LinkedHashSet<>();
        for (PermissionRow row : all) {
            boolean autoView =
                    ACTION_VIEW.equals(row.action()) && menusWithAction.contains(row.menuCode());
            if (requested.contains(row.id()) || autoView) {
                result.add(row.id());
            }
        }
        return result;
    }

    private Map<Long, String> permissionCodes() {
        Map<Long, String> codes = new LinkedHashMap<>();
        sysPermissionMapper.selectAll().forEach(row -> codes.put(row.id(), row.code()));
        return codes;
    }

    private static Set<Long> difference(Set<Long> left, Set<Long> right) {
        Set<Long> result = new LinkedHashSet<>(left);
        result.removeAll(right);
        return result;
    }

    private static List<String> codesOf(Set<Long> ids, Map<Long, String> codes) {
        return codes.entrySet().stream()
                .filter(entry -> ids.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .toList();
    }

    private static String emptyToNull(String text) {
        return text == null || text.isEmpty() ? null : text;
    }
}

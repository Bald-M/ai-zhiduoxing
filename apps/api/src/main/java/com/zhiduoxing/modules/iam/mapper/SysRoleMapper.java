package com.zhiduoxing.modules.iam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiduoxing.modules.iam.dto.RoleDetailResponse.RoleUser;
import com.zhiduoxing.modules.iam.dto.RoleListItem;
import com.zhiduoxing.modules.iam.dto.RoleOption;
import com.zhiduoxing.modules.iam.entity.SysRole;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {

    /** 预置角色在前（按初始化顺序），自定义角色按创建先后。 */
    @Select(
            """
            SELECT r.id AS role_id, r.code, r.name, r.description, r.is_preset,
                (SELECT count(*) FROM sys_user_role ur WHERE ur.role_id = r.id)::int AS user_count
            FROM sys_role r
            ORDER BY r.is_preset DESC, r.id
            """)
    List<RoleListItem> selectRoleList();

    /** 分配角色时的可选角色，顺序与角色列表一致。 */
    @Select(
            """
            SELECT id AS role_id, code, name, description
            FROM sys_role
            ORDER BY is_preset DESC, id
            """)
    List<RoleOption> selectRoleOptions();

    /** 加共享锁读取要分配的角色：与删除角色的行锁互斥，避免分配到正被删除的角色。 */
    @Select(
            """
            <script>
            SELECT * FROM sys_role WHERE id IN
            <foreach collection="roleIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            FOR SHARE
            </script>
            """)
    List<SysRole> selectByIdsForShare(@Param("roleIds") Collection<Long> roleIds);

    /** 锁住超级管理员角色行：串行化所有可能减少启用超级管理员人数的操作，再计数判断是否为最后一个。 */
    @Select("SELECT id FROM sys_role WHERE code = 'SUPER_ADMIN' FOR UPDATE")
    Long lockSuperAdminRole();

    @Select(
            """
            SELECT u.id AS user_id, u.real_name
            FROM sys_user_role ur
            JOIN sys_user u ON u.id = ur.user_id
            WHERE ur.role_id = #{roleId}
            ORDER BY ur.id
            """)
    List<RoleUser> selectUsers(long roleId);

    /** 锁住角色行，串行化同一角色的权限替换和删除。 */
    @Select("SELECT * FROM sys_role WHERE id = #{roleId} FOR UPDATE")
    SysRole selectByIdForUpdate(long roleId);

    @Select("SELECT count(*) FROM sys_user_role WHERE role_id = #{roleId}")
    int countUsers(long roleId);

    @Select("SELECT user_id FROM sys_user_role WHERE role_id = #{roleId}")
    List<Long> selectUserIds(long roleId);

    @Select("SELECT permission_id FROM sys_role_permission WHERE role_id = #{roleId}")
    List<Long> selectPermissionIds(long roleId);

    @Delete("DELETE FROM sys_role_permission WHERE role_id = #{roleId}")
    void deletePermissions(long roleId);

    @Insert(
            """
            <script>
            INSERT INTO sys_role_permission (role_id, permission_id) VALUES
            <foreach collection="permissionIds" item="id" separator=",">(#{roleId}, #{id})</foreach>
            </script>
            """)
    void insertPermissions(
            @Param("roleId") long roleId, @Param("permissionIds") Collection<Long> permissionIds);
}

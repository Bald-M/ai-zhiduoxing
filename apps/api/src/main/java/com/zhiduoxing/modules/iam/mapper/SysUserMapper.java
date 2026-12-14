package com.zhiduoxing.modules.iam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zhiduoxing.modules.iam.dto.RoleSummary;
import com.zhiduoxing.modules.iam.dto.SysUserOption;
import com.zhiduoxing.modules.iam.entity.SysUser;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /** 用户 ID 与其拥有的一个权限点编码。 */
    record UserPermissionCode(long userId, String code) {}

    /** 系统用户列表的一行，不含角色。 */
    record SysUserRow(
            long userId,
            String username,
            String realName,
            String status,
            OffsetDateTime lastLoginAt) {}

    /** 用户 ID 与其拥有的一个角色。 */
    record UserRole(long userId, long roleId, String name, String code) {}

    /** keyword 已转义 LIKE 通配符（PostgreSQL 默认以反斜杠转义）；按创建先后排列。 */
    @Select(
            """
            <script>
            SELECT id AS user_id, username, real_name, status, last_login_at
            FROM sys_user
            <where>
                <if test="keyword != null">
                    AND (username ILIKE '%' || #{keyword} || '%' OR real_name ILIKE '%' || #{keyword} || '%')
                </if>
                <if test="status != null">AND status = #{status}</if>
            </where>
            ORDER BY id
            </script>
            """)
    IPage<SysUserRow> selectUserPage(
            IPage<SysUserRow> page,
            @Param("keyword") String keyword,
            @Param("status") String status);

    /** 多个用户各自的角色，预置角色在前。 */
    @Select(
            """
            <script>
            SELECT ur.user_id, r.id AS role_id, r.name, r.code
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id IN
            <foreach collection="userIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY ur.user_id, r.is_preset DESC, r.id
            </script>
            """)
    List<UserRole> selectRolesOfUsers(@Param("userIds") Collection<Long> userIds);

    /** 全部系统用户（含已停用），按创建先后。 */
    @Select("SELECT id AS user_id, real_name, username FROM sys_user ORDER BY id")
    List<SysUserOption> selectUserOptions();

    /** 锁住用户行，串行化对同一用户的编辑、启停和删除。 */
    @Select("SELECT * FROM sys_user WHERE id = #{userId} FOR UPDATE")
    SysUser selectByIdForUpdate(long userId);

    @Select("SELECT role_id FROM sys_user_role WHERE user_id = #{userId} ORDER BY role_id")
    List<Long> selectRoleIds(long userId);

    /** 除该用户外仍处于启用状态的超级管理员人数。 */
    @Select(
            """
            SELECT count(DISTINCT u.id)
            FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id
            JOIN sys_role r ON r.id = ur.role_id
            WHERE r.code = 'SUPER_ADMIN' AND u.status = 'ENABLED' AND u.id <> #{userId}
            """)
    int countOtherEnabledSuperAdmins(long userId);

    @Delete("DELETE FROM sys_user_role WHERE user_id = #{userId}")
    void deleteRoles(long userId);

    @Insert(
            """
            <script>
            INSERT INTO sys_user_role (user_id, role_id) VALUES
            <foreach collection="roleIds" item="id" separator=",">(#{userId}, #{id})</foreach>
            </script>
            """)
    void insertRoles(@Param("userId") long userId, @Param("roleIds") Collection<Long> roleIds);

    @Select(
            """
            SELECT r.id AS role_id, r.name, r.code
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id = #{userId}
            ORDER BY r.id
            """)
    List<RoleSummary> selectRoles(long userId);

    /** 多个用户各自的权限点并集，按权限点顺序。 */
    @Select(
            """
            <script>
            SELECT x.user_id, x.code
            FROM (
                SELECT DISTINCT ur.user_id, p.code, p.sort_order
                FROM sys_user_role ur
                JOIN sys_role_permission rp ON rp.role_id = ur.role_id
                JOIN sys_permission p ON p.id = rp.permission_id
                WHERE ur.user_id IN
                <foreach collection="userIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ) x
            ORDER BY x.user_id, x.sort_order
            </script>
            """)
    List<UserPermissionCode> selectPermissionCodesOfUsers(
            @Param("userIds") Collection<Long> userIds);

    /** 给定用户中拥有超级管理员角色的用户。 */
    @Select(
            """
            <script>
            SELECT ur.user_id
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            WHERE r.code = 'SUPER_ADMIN' AND ur.user_id IN
            <foreach collection="userIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    Set<Long> selectSuperAdminUserIds(@Param("userIds") Collection<Long> userIds);

    @Select("SELECT code FROM sys_permission ORDER BY sort_order")
    List<String> selectAllPermissionCodes();

    /** 只更新最近登录时间：登录不算对账号资料的修改，不动 updated_at。 */
    @Update("UPDATE sys_user SET last_login_at = now() WHERE id = #{userId}")
    void updateLastLoginAt(long userId);
}

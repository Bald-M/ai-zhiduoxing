package com.zhiduoxing.modules.iam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiduoxing.modules.iam.dto.RoleSummary;
import com.zhiduoxing.modules.iam.entity.SysUser;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select(
            """
            SELECT r.id AS role_id, r.name, r.code
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id = #{userId}
            ORDER BY r.id
            """)
    List<RoleSummary> selectRoles(long userId);

    /** 用户全部角色的权限点并集。 */
    @Select(
            """
            SELECT p.code
            FROM sys_permission p
            WHERE p.id IN (
                SELECT rp.permission_id
                FROM sys_user_role ur
                JOIN sys_role_permission rp ON rp.role_id = ur.role_id
                WHERE ur.user_id = #{userId})
            ORDER BY p.sort_order
            """)
    List<String> selectPermissionCodes(long userId);

    @Select("SELECT code FROM sys_permission ORDER BY sort_order")
    List<String> selectAllPermissionCodes();

    /** 只更新最近登录时间：登录不算对账号资料的修改，不动 updated_at。 */
    @Update("UPDATE sys_user SET last_login_at = now() WHERE id = #{userId}")
    void updateLastLoginAt(long userId);
}

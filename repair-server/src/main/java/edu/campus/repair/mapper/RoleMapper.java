package edu.campus.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import edu.campus.repair.entity.Role;
import edu.campus.repair.entity.RoleCode;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 角色 Mapper，负责 role 与用户角色关系的读取。
 */
public interface RoleMapper extends BaseMapper<Role> {
    /**
     * 按角色码查询角色。
     *
     * @param code 角色码
     * @return 角色；不存在时为 null
     */
    @Select("SELECT * FROM `role` WHERE code = #{code} LIMIT 1")
    Role selectByCode(@Param("code") RoleCode code);

    /**
     * 查询用户拥有的角色。
     *
     * @param userId 用户 ID
     * @return 角色列表
     */
    @Select("SELECT r.* FROM `role` r JOIN user_role ur ON ur.role_id = r.id WHERE ur.user_id = #{userId}")
    List<Role> selectByUserId(@Param("userId") Long userId);

    /**
     * 写入角色与权限关联。
     *
     * @param roleId 角色 ID
     * @param permissionId 权限 ID
     * @return 影响行数
     */
    @Insert("INSERT INTO role_permission (role_id, permission_id) VALUES (#{roleId}, #{permissionId})")
    int insertRolePermission(@Param("roleId") Short roleId, @Param("permissionId") Integer permissionId);
    /** @return Number of administrator accounts. */
    @Select("SELECT COUNT(*) FROM user_role ur JOIN `role` r ON r.id = ur.role_id WHERE r.code = 'ADMIN'")
    long countAdministrators();
}

package edu.campus.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import edu.campus.repair.entity.Permission;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 权限 Mapper，负责 permission 与角色权限关系的读取。
 */
public interface PermissionMapper extends BaseMapper<Permission> {
    /**
     * 查询角色拥有的权限。
     *
     * @param roleId 角色 ID
     * @return 权限列表
     */
    @Select("SELECT p.* FROM permission p JOIN role_permission rp ON rp.permission_id = p.id WHERE rp.role_id = #{roleId}")
    List<Permission> selectByRoleId(@Param("roleId") Short roleId);
}
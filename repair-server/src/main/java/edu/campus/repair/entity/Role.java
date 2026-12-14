package edu.campus.repair.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 角色实体，对应 role 表。
 */
@TableName("`role`")
@Getter
@Setter
@NoArgsConstructor
public class Role {
    /** 角色主键。 */
    @TableId(type = IdType.AUTO)
    private Short id;

    /** 角色码：REPORTER/WORKER/ADMIN。 */
    private RoleCode code;

    /** 显示名。 */
    private String name;

    /** 说明。 */
    private String description;

    /** 权限集合，非数据库列，由 Mapper 查询后装配。 */
    @TableField(exist = false)
    private Set<Permission> permissions = new LinkedHashSet<>();

    /**
     * 判断角色是否拥有指定权限码。
     *
     * @param permissionCode 权限码
     * @return 是否拥有
     */
    public boolean hasPermission(String permissionCode) {
        return permissions.stream().anyMatch(permission -> permission.matches(permissionCode));
    }

    /**
     * 判断是否为管理员角色。
     *
     * @return 是否 ADMIN
     */
    public boolean isAdmin() {
        return code == RoleCode.ADMIN;
    }
}
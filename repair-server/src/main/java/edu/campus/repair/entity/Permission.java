package edu.campus.repair.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 权限码实体，对应 permission 表。
 */
@TableName("permission")
@Getter
@Setter
@NoArgsConstructor
public class Permission {
    /** 权限主键。 */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 唯一权限码，如 REPORT_CREATE。 */
    private String code;

    /** 显示名。 */
    private String name;

    /** 说明。 */
    private String description;

    /**
     * 判断权限码是否匹配。
     *
     * @param permissionCode 待比较的权限码
     * @return 是否匹配
     */
    public boolean matches(String permissionCode) {
        return code != null && code.equals(permissionCode);
    }
}
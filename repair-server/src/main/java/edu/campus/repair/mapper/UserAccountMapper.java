package edu.campus.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import edu.campus.repair.entity.UserAccount;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 账号 Mapper，负责 user_account 与 user_role 的读写。
 */
public interface UserAccountMapper extends BaseMapper<UserAccount> {
    /**
     * 按登录名查询账号。
     *
     * @param username 登录名
     * @return 账号；不存在时为 null
     */
    @Select("SELECT a.* FROM user_account a JOIN user_profile p ON p.user_id = a.id WHERE p.employee_no = #{employeeNo}")
    UserAccount selectByEmployeeNo(@Param("employeeNo") String employeeNo);

    /**
     * 统计用户名是否已存在。
     *
     * @param username 登录名
     * @return 数量
     */
    @Select("SELECT COUNT(*) FROM user_account WHERE username = #{username}")
    int countByUsername(@Param("username") String username);

    /**
     * 写入用户与角色关联。
     *
     * @param userId 用户 ID
     * @param roleId 角色 ID
     * @return 影响行数
     */
    @Insert("INSERT INTO user_role (user_id, role_id) VALUES (#{userId}, #{roleId})")
    int insertUserRole(@Param("userId") Long userId, @Param("roleId") Short roleId);
}
package edu.campus.repair.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 账号实体，对应 user_account 表。
 *
 * <p>承载密码哈希、账号状态、首登改密标记、tokenVersion、登录失败计数与角色关系。</p>
 */
@TableName("user_account")
@Getter
@Setter
@NoArgsConstructor
public class UserAccount {
    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录名（学号/工号）。 */
    private String username;

    /** BCrypt 密码哈希。 */
    private String passwordHash;

    /** 账号状态。 */
    private AccountStatus status = AccountStatus.ACTIVE;

    /** 是否必须在下次登录后修改密码。 */
    private boolean mustChangePassword = true;

    /** JWT 失效版本，改密/重置/禁用时递增。 */
    private Integer tokenVersion = 0;

    /** 连续登录失败次数。 */
    private Integer failedLoginCount = 0;

    /** 锁定截止时间；成功登录时清空。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Instant lockedUntil;

    /** 最近登录时间。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Instant lastLoginAt;

    /** 乐观锁版本。 */
    @Version
    private Integer version = 0;

    /** 创建时间。 */
    private Instant createdAt;

    /** 更新时间。 */
    private Instant updatedAt;

    /** 角色集合，非数据库列，由 Mapper 查询后装配。 */
    @TableField(exist = false)
    private Set<Role> roles = new LinkedHashSet<>();

    /**
     * 校验明文密码。
     *
     * @param raw 明文密码
     * @param encoder 密码编码器
     * @return 是否匹配
     */
    public boolean verifyPassword(String raw, PasswordEncoder encoder) {
        return encoder.matches(raw, passwordHash);
    }

    /**
     * 记录登录成功，清零失败计数与锁定。
     *
     * @param now 当前时间
     */
    public void recordLoginSuccess(Instant now) {
        failedLoginCount = 0;
        lockedUntil = null;
        lastLoginAt = now;
    }

    /**
     * 记录一次登录失败；达到上限时设置锁定时长。
     *
     * @param maxAttempts 最大失败次数
     * @param lockDuration 锁定时长
     * @param now 当前时间
     */
    public void recordLoginFailure(int maxAttempts, Duration lockDuration, Instant now) {
        failedLoginCount = failedLoginCount == null ? 1 : failedLoginCount + 1;
        if (failedLoginCount >= maxAttempts) {
            lockedUntil = now.plus(lockDuration);
        }
    }

    /**
     * 判断账号当前是否处于锁定期。
     *
     * @param now 当前时间
     * @return 是否锁定
     */
    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /**
     * 修改密码并递增 tokenVersion。
     *
     * @param newHash 新密码哈希
     */
    public void changePassword(String newHash) {
        passwordHash = newHash;
        mustChangePassword = false;
        tokenVersion = tokenVersion == null ? 1 : tokenVersion + 1;
    }

    /**
     * 重置密码为初始密码并递增 tokenVersion。
     *
     * @param initialHash 初始密码哈希
     */
    public void resetPassword(String initialHash) {
        passwordHash = initialHash;
        mustChangePassword = true;
        tokenVersion = tokenVersion == null ? 1 : tokenVersion + 1;
    }

    /**
     * 禁用账号并递增 tokenVersion，使旧 JWT 立即失效。
     */
    public void disable() {
        status = AccountStatus.DISABLED;
        tokenVersion = tokenVersion == null ? 1 : tokenVersion + 1;
    }

    /**
     * 启用账号；不恢复旧 token。
     */
    public void enable() {
        status = AccountStatus.ACTIVE;
    }

    /**
     * 判断账号是否启用。
     *
     * @return 是否启用
     */
    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }
}
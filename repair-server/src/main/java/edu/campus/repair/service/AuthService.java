package edu.campus.repair.service;

import edu.campus.repair.common.dto.AuditEvent;
import edu.campus.repair.common.dto.AuditFailure;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.dto.ClientContext;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.dto.LoginCommand;
import edu.campus.repair.common.dto.LoginResult;
import edu.campus.repair.common.security.Token;
import edu.campus.repair.common.security.TokenStore;
import edu.campus.repair.entity.Permission;
import edu.campus.repair.entity.Role;
import edu.campus.repair.entity.RoleCode;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.entity.UserProfile;
import edu.campus.repair.mapper.PermissionMapper;
import edu.campus.repair.mapper.RoleMapper;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.mapper.UserProfileMapper;
import edu.campus.repair.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 认证服务：登录、登出、当前用户、首登改密、JWT 签发与 Redis allowlist。
 */
@Service
@RequiredArgsConstructor
public class AuthService {
    private static final String AUDIT_VIEW = "AUDIT_VIEW";
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserAccountMapper userAccountMapper;
    private final UserProfileMapper userProfileMapper;
    private final RoleMapper roleMapper;
    private final PermissionMapper permissionMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TokenStore tokenStore;
    private final DatabaseAuditService audit;
    private final SecurityAuditReporter failureAudit;
    private final TransactionTemplate transactions;
    private final Clock clock;

    /**
     * 登录并签发 JWT。
     *
     * <p>不包事务：失败计数与最近登录时间各自是单条更新，且失败计数必须在返回 401 前落库。</p>
     *
     * @param command 登录命令
     * @param clientContext 客户端上下文
     * @return 登录结果
     */
    public LoginResult login(LoginCommand command, ClientContext clientContext) {
        Instant now = clock.instant();
        UserAccount user = userAccountMapper.selectByEmployeeNo(command.employeeNo().strip());
        if (user == null) {
            failure("LOGIN", null, "DENIED", "BAD_CREDENTIALS");
            throw unauthorized("学号、工号或密码错误");
        }

        if (!user.isActive() || user.isLocked(now)) {
            failure("LOGIN", null, "DENIED", "ACCOUNT_UNAVAILABLE");
            throw unauthorized("学号、工号或密码错误");
        }

        if (!user.verifyPassword(command.password(), passwordEncoder)) {
            user.recordLoginFailure(MAX_FAILED_ATTEMPTS, LOCK_DURATION, now);
            userAccountMapper.updateById(user);
            failure("LOGIN", null, "DENIED", "BAD_CREDENTIALS");
            throw unauthorized("学号、工号或密码错误");
        }

        user.recordLoginSuccess(now);
        loadRoles(user);
        try {
            transactions.executeWithoutResult(status -> {
                assertUpdated(userAccountMapper.updateById(user));
                audit.appendVerified(event("LOGIN", user.getId(), UUID.randomUUID().toString()), user.getId(), roleCodes(user));
            });
        } catch (RuntimeException ex) {
            failure("LOGIN", user.getId(), "FAILURE", "WRITE_FAILED");
            throw ex;
        }
        try {
            return issueToken(user);
        } catch (RuntimeException ex) {
            failure("LOGIN", user.getId(), "FAILURE", "WRITE_FAILED");
            throw ex;
        }
    }

    /**
     * 删除 token 并记录登出审计。
     *
     * @param userId 用户 ID
     * @param jti token 唯一 ID
     */
    public void logout(long userId, String jti) {
        try {
            tokenStore.delete(jti);
        } catch (RuntimeException ex) {
            failure("LOGOUT", userId, "FAILURE", "SESSION_REVOKE_FAILED");
            throw ex;
        }
        try {
            transactions.executeWithoutResult(status -> audit.appendInTransaction(event("LOGOUT", userId, UUID.randomUUID().toString())));
        } catch (RuntimeException ex) {
            failure("LOGOUT", userId, "FAILURE", "WRITE_FAILED");
        }
    }

    /**
     * 查询当前用户上下文。
     *
     * @param userId 用户 ID
     * @return 当前用户
     */
    @Transactional(readOnly = true)
    public CurrentUser currentUser(long userId) {
        UserAccount user = userAccountMapper.selectById(userId);
        if (user == null) {
            throw new BizException(BizCode.NOT_FOUND, "USER_NOT_FOUND", "账号不存在");
        }
        loadRoles(user);
        return toCurrentUser(user);
    }

    /**
     * 修改密码并签发新 token。
     *
     * @param userId 用户 ID
     * @param oldPassword 当前密码
     * @param newPassword 新密码
     * @return 新登录结果
     */
    public LoginResult changePassword(long userId, String oldPassword, String newPassword) {
        UserAccount user;
        try {
            user = savePassword(userId, oldPassword, newPassword);
        } catch (BizException ex) {
            String reason = switch (ex.reason()) {
                case "BAD_CREDENTIALS", "PASSWORD_POLICY", "CONCURRENT_UPDATE" -> ex.reason();
                case "USER_NOT_FOUND" -> "NOT_FOUND";
                default -> "WRITE_FAILED";
            };
            failure("CHANGE_PASSWORD", userId, ex.code() == BizCode.INTERNAL ? "FAILURE" : "DENIED", reason);
            throw ex;
        }
        try {
            return issueToken(user);
        } catch (RuntimeException ex) {
            failure("CHANGE_PASSWORD", userId, "FAILURE", "WRITE_FAILED");
            throw new BizException(BizCode.INTERNAL, "PASSWORD_CHANGED_RELOGIN", "密码已修改，请重新登录");
        }
    }

    /** 校验旧密码并提交账号变更及其审计，之后才签发 Redis 会话。 */
    private UserAccount savePassword(long userId, String oldPassword, String newPassword) {
        UserAccount user = userAccountMapper.selectById(userId);
        if (user == null) {
            throw new BizException(BizCode.NOT_FOUND, "USER_NOT_FOUND", "账号不存在");
        }

        if (!user.verifyPassword(oldPassword, passwordEncoder)) {
            throw unauthorized("当前密码错误");
        }
        if (oldPassword.equals(newPassword)) {
            throw new BizException(BizCode.VALIDATION, "PASSWORD_POLICY", "新密码不能与当前密码相同");
        }
        UserProfile profile = userProfileMapper.selectById(userId);
        assertPasswordPolicy(newPassword, profile == null ? null : profile.getEmployeeNo());

        user.changePassword(passwordEncoder.encode(newPassword));
        transactions.executeWithoutResult(status -> {
            assertUpdated(userAccountMapper.updateById(user));
            audit.appendInTransaction(event("CHANGE_PASSWORD", userId, "v:" + user.getTokenVersion()));
        });
        return user;
    }

    /** 乐观锁需要仅更新一行。 */
    private void assertUpdated(int updated) {
        if (updated != 1) {
            throw new BizException(BizCode.CONFLICT, "CONCURRENT_UPDATE", "账号已被其他操作修改，请重试");
        }
    }

    /** 只发送固定操作与资源元数据。 */
    private AuditEvent event(String action, long id, String operationId) {
        return new AuditEvent(action, "USER_ACCOUNT", id, operationId, Map.of(), Map.of());
    }

    /** 不包含密码、账号输入、令牌和网络信息。 */
    private void failure(String action, Long id, String result, String reason) {
        failureAudit.recordFailure(new AuditFailure(action, "USER_ACCOUNT", id, UUID.randomUUID().toString(), result, reason));
    }

    /**
     * 装配用户角色及角色权限。
     *
     * @param user 用户
     */
    private void loadRoles(UserAccount user) {
        List<Role> roles = roleMapper.selectByUserId(user.getId());
        roles.forEach(role -> {
            List<Permission> granted = permissionMapper.selectByRoleId(role.getId());
            if (role.getCode() != RoleCode.ADMIN) {
                role.setPermissions(new LinkedHashSet<>(granted));
                return;
            }
            // 保留旧管理权限，但审计查看只能来自实际 ADMIN 角色授权。
            boolean auditGranted = granted.stream().anyMatch(p -> AUDIT_VIEW.equals(p.getCode()));
            role.setPermissions(new LinkedHashSet<>(permissionMapper.selectList(null).stream()
                    .filter(p -> !AUDIT_VIEW.equals(p.getCode()) || auditGranted).toList()));
        });
        user.setRoles(new LinkedHashSet<>(roles));
    }

    /**
     * 签发 token、写入 Redis allowlist 并组装登录结果。
     *
     * @param user 用户
     * @return 登录结果
     */
    private LoginResult issueToken(UserAccount user) {
        loadRoles(user);
        List<String> roles = roleCodes(user);
        List<String> permissions = permissionCodes(user);
        Token token = jwtUtil.generate(user, roles, permissions);
        Duration remaining = Duration.between(clock.instant(), token.expiresAt());
        if (!remaining.isNegative() && !remaining.isZero()) {
            tokenStore.save(token.jti(), user.getId(), remaining);
        }
        return new LoginResult(token.value(), "Bearer", jwtUtil.ttlSeconds(), toCurrentUser(user));
    }

    /**
     * 返回角色码列表。
     *
     * @param user 用户
     * @return 角色码
     */
    private List<String> roleCodes(UserAccount user) {
        return user.getRoles().stream().map(role -> role.getCode().name()).sorted().toList();
    }

    /**
     * 返回权限码列表。
     *
     * @param user 用户
     * @return 权限码
     */
    private List<String> permissionCodes(UserAccount user) {
        return user.getRoles().stream()
                .flatMap(role -> role.getPermissions().stream()
                        .filter(p -> !AUDIT_VIEW.equals(p.getCode()) || role.getCode() == RoleCode.ADMIN))
                .map(Permission::getCode)
                .distinct()
                .sorted()
                .toList();
    }

    /**
     * 转换为当前用户视图。
     *
     * @param user 用户
     * @return 当前用户
     */
    private CurrentUser toCurrentUser(UserAccount user) {
        UserProfile profile = userProfileMapper.selectById(user.getId());
        String displayName = profile == null ? user.getUsername() : profile.getDisplayName();
        return new CurrentUser(
                user.getId(),
                user.getUsername(),
                displayName,
                roleCodes(user),
                permissionCodes(user),
                user.isMustChangePassword()
        );
    }

    /**
     * 校验密码策略。
     *
     * @param raw 新密码
     * @param employeeNo 用户名
     */
    private void assertPasswordPolicy(String raw, String employeeNo) {
        if (raw == null || raw.length() < 8 || raw.length() > 64) {
            throw new BizException(BizCode.VALIDATION, "PASSWORD_POLICY", "密码长度需为 8–64 位");
        }
        int categories = 0;
        if (raw.matches(".*[A-Z].*")) {
            categories++;
        }
        if (raw.matches(".*[a-z].*")) {
            categories++;
        }
        if (raw.matches(".*[0-9].*")) {
            categories++;
        }
        if (raw.matches(".*[^A-Za-z0-9].*")) {
            categories++;
        }
        if (categories < 3) {
            throw new BizException(BizCode.VALIDATION, "PASSWORD_POLICY", "密码至少包含大写、小写、数字、符号中的三类");
        }
        if (raw.equalsIgnoreCase(employeeNo)) {
            throw new BizException(BizCode.VALIDATION, "PASSWORD_POLICY", "新密码不能等于学号或工号");
        }
    }

    /**
     * 构造统一 401 异常。
     *
     * @param message 提示
     * @return 业务异常
     */
    private BizException unauthorized(String message) {
        return new BizException(BizCode.UNAUTHORIZED, "BAD_CREDENTIALS", message);
    }
}
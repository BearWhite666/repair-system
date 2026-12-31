package edu.campus.repair.service;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.dto.ClientContext;
import edu.campus.repair.common.dto.LoginCommand;
import edu.campus.repair.common.dto.LoginResult;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.security.Token;
import edu.campus.repair.common.security.TokenStore;
import edu.campus.repair.entity.AccountStatus;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Stream;
import java.util.function.Consumer;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AuthService 单元测试：密码策略（TC-auth-U-01）与登录控制流路径（TC-auth-U-05）。
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
    private static final String OLD_PASSWORD = "OldPass1!";
    private static final String PASSWORD_HASH = "hash";
    private static final ClientContext CLIENT = new ClientContext("127.0.0.1", "test");

    @Mock
    private UserAccountMapper userAccountMapper;
    @Mock
    private UserProfileMapper userProfileMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private PermissionMapper permissionMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private TokenStore tokenStore;
    @Mock
    private DatabaseAuditService audit;
    @Mock
    private SecurityAuditReporter failureAudit;
    @Mock
    private TransactionTemplate transactions;

    private AuthService authService;
    private UserAccount user;
    private Role reporter;
    private Permission reportCreate;

    /**
     * 初始化固定用户、角色与权限。
     */
    @BeforeEach
    void setUp() {
        authService = new AuthService(
                userAccountMapper,
                userProfileMapper,
                roleMapper,
                permissionMapper,
                passwordEncoder,
                jwtUtil,
                tokenStore,
                audit,
                failureAudit,
                transactions,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );

        org.mockito.Mockito.lenient().doAnswer(call -> {
            Consumer<TransactionStatus> callback = call.getArgument(0);
            callback.accept(org.mockito.Mockito.mock(TransactionStatus.class));
            return null;
        }).when(transactions).executeWithoutResult(any());

        reportCreate = new Permission();
        reportCreate.setId(1);
        reportCreate.setCode("REPORT_CREATE");
        reporter = new Role();
        reporter.setId((short) 1);
        reporter.setCode(RoleCode.REPORTER);

        user = account(100L, "reporter1");
    }

    /** 真实角色缺少 AUDIT_VIEW 时不随管理员通用字典权限下发。 */
    @Test
    void auditViewRequiresActualAdminGrant() {
        Role adminRole = new Role();
        adminRole.setId((short) 3);
        adminRole.setCode(RoleCode.ADMIN);
        Permission auditView = new Permission();
        auditView.setId(9);
        auditView.setCode("AUDIT_VIEW");
        when(userAccountMapper.selectById(100L)).thenReturn(user);
        when(roleMapper.selectByUserId(100L)).thenReturn(List.of(adminRole));
        when(permissionMapper.selectList(null)).thenReturn(List.of(reportCreate, auditView));
        when(permissionMapper.selectByRoleId((short) 3)).thenReturn(List.of(), List.of(auditView));
        assertThat(authService.currentUser(100L).permissions()).containsExactly("REPORT_CREATE");
        assertThat(authService.currentUser(100L).permissions()).containsExactly("AUDIT_VIEW", "REPORT_CREATE");
    }

    /**
     * 密码策略用例数据：用户 ID、旧密码、新密码、是否成功、失败时的错误码与原因。
     *
     * @return 用例数据
     */
    public static Stream<Arguments> passwordPolicyCases() {
        return Stream.of(
                Arguments.of(100L, OLD_PASSWORD, "Ab1!aaaa", true, null, null),
                Arguments.of(100L, OLD_PASSWORD, "Ab1aaaaa", true, null, null),
                Arguments.of(100L, OLD_PASSWORD, "Ab1!aaa", false, BizCode.VALIDATION, "PASSWORD_POLICY"),
                Arguments.of(100L, OLD_PASSWORD, "Ab1!" + "a".repeat(60), true, null, null),
                Arguments.of(100L, OLD_PASSWORD, "Ab1!" + "a".repeat(61), false, BizCode.VALIDATION, "PASSWORD_POLICY"),
                Arguments.of(100L, OLD_PASSWORD, "abcdefgh", false, BizCode.VALIDATION, "PASSWORD_POLICY"),
                Arguments.of(100L, OLD_PASSWORD, "abcdefg1", false, BizCode.VALIDATION, "PASSWORD_POLICY"),
                Arguments.of(102L, OLD_PASSWORD, "Ab1!aaab", true, null, null),
                Arguments.of(102L, OLD_PASSWORD, "Ab1!aaaa", false, BizCode.VALIDATION, "PASSWORD_POLICY"),
                Arguments.of(100L, OLD_PASSWORD, OLD_PASSWORD, false, BizCode.VALIDATION, "PASSWORD_POLICY"),
                Arguments.of(100L, "WrongOld1!", "Ab1!aaaa", false, BizCode.UNAUTHORIZED, "BAD_CREDENTIALS")
        );
    }

    /**
     * 不存在、禁用、锁定三种账号的登录路径：用户名、账号是否存在、账号状态、锁定截止。
     *
     * @return 用例数据
     */
    public static Stream<Arguments> unavailableOrUnknownAccounts() {
        return Stream.of(
                Arguments.of("no_such_user", false, AccountStatus.ACTIVE, null),
                Arguments.of("reporter1", true, AccountStatus.DISABLED, null),
                Arguments.of("reporter1", true, AccountStatus.ACTIVE, NOW.plusSeconds(600))
        );
    }

    /**
     * 密码错误路径：登录前失败次数、登录后失败次数、登录后是否锁定。
     *
     * @return 用例数据
     */
    public static Stream<Arguments> wrongPasswordAttempts() {
        return Stream.of(
                Arguments.of(0, 1, false),
                Arguments.of(4, 5, true)
        );
    }

    /**
     * 登录成功时签发 token 并清零失败计数。
     */
    @Test
    void loginSuccessIssuesTokenAndResetsFailures() {
        when(userAccountMapper.selectByEmployeeNo("reporter1")).thenReturn(user);
        when(passwordEncoder.matches(OLD_PASSWORD, PASSWORD_HASH)).thenReturn(true);
        when(userAccountMapper.updateById(user)).thenReturn(1);
        stubAuthorities(100L);
        when(userProfileMapper.selectById(100L)).thenReturn(null);

        LoginResult result = authService.login(new LoginCommand("reporter1", OLD_PASSWORD), CLIENT);

        assertThat(result.token()).isEqualTo("token");
        assertThat(result.user().roles()).containsExactly("REPORTER");
        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.getLastLoginAt()).isEqualTo(NOW);
        verify(tokenStore).save("jti-1", 100L, Duration.ofSeconds(7200));
        verify(audit).appendVerified(org.mockito.ArgumentMatchers.argThat(e -> e.action().equals("LOGIN") && e.resourceId() == 100L),
                org.mockito.ArgumentMatchers.eq(100L), org.mockito.ArgumentMatchers.eq(List.of("REPORTER")));
    }

    /**
     * 账号不存在、禁用或锁定时不校验密码、不落库、不签发 token，统一返回 40101。
     *
     * @param username 登录名
     * @param exists 账号是否存在
     * @param status 账号状态
     * @param lockedUntil 锁定截止；未锁定为 null
     */
    @ParameterizedTest(name = "账号不可用 #{index}：{0} 状态={2}")
    @MethodSource("unavailableOrUnknownAccounts")
    void loginRejectsUnknownOrUnavailableAccount(
            String username, boolean exists, AccountStatus status, Instant lockedUntil) {
        if (exists) {
            user.setStatus(status);
            user.setLockedUntil(lockedUntil);
            when(userAccountMapper.selectByEmployeeNo(username)).thenReturn(user);
        }

        assertThatThrownBy(() -> authService.login(new LoginCommand(username, OLD_PASSWORD), CLIENT))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).code())
                .isEqualTo(BizCode.UNAUTHORIZED);

        verify(passwordEncoder, never()).matches(any(), any());
        verify(userAccountMapper, never()).updateById(any(UserAccount.class));
        verify(jwtUtil, never()).generate(any(), anyList(), anyList());
        verify(failureAudit).recordFailure(org.mockito.ArgumentMatchers.argThat(e -> e.action().equals("LOGIN")
                && e.reasonCode().equals(exists ? "ACCOUNT_UNAVAILABLE" : "BAD_CREDENTIALS")
                && e.result().equals("DENIED") && e.resourceId() == null));
    }

    /**
     * 密码错误时失败计数加一并落库；第 5 次失败触发锁定。
     *
     * @param before 登录前失败次数
     * @param after 登录后失败次数
     * @param locked 登录后是否锁定
     */
    @ParameterizedTest(name = "密码错误 #{index}：已失败 {0} 次 → {1} 次，锁定={2}")
    @MethodSource("wrongPasswordAttempts")
    void wrongPasswordCountsFailure(int before, int after, boolean locked) {
        user.setFailedLoginCount(before);
        when(userAccountMapper.selectByEmployeeNo("reporter1")).thenReturn(user);
        when(passwordEncoder.matches("WrongPass1!", PASSWORD_HASH)).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginCommand("reporter1", "WrongPass1!"), CLIENT))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).reason())
                .isEqualTo("BAD_CREDENTIALS");

        assertThat(user.getFailedLoginCount()).isEqualTo(after);
        assertThat(user.isLocked(NOW)).isEqualTo(locked);
        verify(userAccountMapper).updateById(user);
        verify(jwtUtil, never()).generate(any(), anyList(), anyList());
        verify(failureAudit).recordFailure(org.mockito.ArgumentMatchers.argThat(e -> e.action().equals("LOGIN")
                && e.reasonCode().equals("BAD_CREDENTIALS") && e.resourceId() == null));
    }

    /**
     * 改密按密码策略放行或拒绝；被拒绝时不编码、不签发、不写审计，账号状态不变。
     *
     * @param userId 用户 ID
     * @param oldPassword 旧密码
     * @param newPassword 新密码
     * @param success 是否应成功
     * @param errorCode 失败时的错误码
     * @param reason 失败时的原因
     */
    @ParameterizedTest(name = "密码策略 #{index}：用户 {0} 新密码 {2} → 成功={3}")
    @MethodSource("passwordPolicyCases")
    void changePasswordAppliesPolicy(
            long userId, String oldPassword, String newPassword, boolean success, BizCode errorCode, String reason) {
        UserAccount account = account(userId, userId == 100L ? "zhangsan" : "Ab1!aaaa");
        when(userAccountMapper.selectById(userId)).thenReturn(account);
        when(passwordEncoder.matches(oldPassword, PASSWORD_HASH)).thenReturn(OLD_PASSWORD.equals(oldPassword));
        if (!success && userId == 102L) {
            UserProfile profile = new UserProfile();
            profile.setEmployeeNo("Ab1!aaaa");
            when(userProfileMapper.selectById(userId)).thenReturn(profile);
        }
        if (success) {
            when(passwordEncoder.encode(newPassword)).thenReturn("newHash");
            when(userAccountMapper.updateById(account)).thenReturn(1);
            stubAuthorities(userId);
        }

        if (success) {
            LoginResult result = authService.changePassword(userId, oldPassword, newPassword);

            assertThat(result.token()).isEqualTo("token");
            assertThat(account.getPasswordHash()).isEqualTo("newHash");
            assertThat(account.isMustChangePassword()).isFalse();
            assertThat(account.getTokenVersion()).isEqualTo(4);
            verify(tokenStore).save("jti-1", userId, Duration.ofSeconds(7200));
            verify(audit).appendInTransaction(org.mockito.ArgumentMatchers.argThat(e -> e.action().equals("CHANGE_PASSWORD")
                    && e.resourceId() == userId && e.operationId().equals("v:4")));
        } else {
            assertThatThrownBy(() -> authService.changePassword(userId, oldPassword, newPassword))
                    .isInstanceOf(BizException.class)
                    .extracting(ex -> ((BizException) ex).code(), ex -> ((BizException) ex).reason())
                    .containsExactly(errorCode, reason);

            assertThat(account.getPasswordHash()).isEqualTo(PASSWORD_HASH);
            assertThat(account.getTokenVersion()).isEqualTo(3);
            verify(passwordEncoder, never()).encode(any());
            verify(jwtUtil, never()).generate(any(), anyList(), anyList());
            verify(tokenStore, never()).save(any(), anyLong(), any());
            verify(audit, never()).appendInTransaction(any());
        }
    }

    /**
     * 并发改密时乐观锁更新 0 行：返回 409，不签发 token、不写成功审计。
     */
    @Test
    void changePasswordRejectsConcurrentUpdate() {
        long userId = 100L;
        UserAccount account = account(userId, "zhangsan");
        when(userAccountMapper.selectById(userId)).thenReturn(account);
        when(passwordEncoder.matches(OLD_PASSWORD, PASSWORD_HASH)).thenReturn(true);
        when(passwordEncoder.encode("NewPass1!")).thenReturn("newHash");
        when(userAccountMapper.updateById(account)).thenReturn(0);

        assertThatThrownBy(() -> authService.changePassword(userId, OLD_PASSWORD, "NewPass1!"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).code(), ex -> ((BizException) ex).reason())
                .containsExactly(BizCode.CONFLICT, "CONCURRENT_UPDATE");

        verify(jwtUtil, never()).generate(any(), anyList(), anyList());
        verify(tokenStore, never()).save(any(), anyLong(), any());
        verify(audit, never()).appendInTransaction(any());
    }

    /**
     * 当前用户返回资料姓名与权限。
     */
    @Test
    void currentUserIncludesProfileDisplayName() {
        when(userAccountMapper.selectById(100L)).thenReturn(user);
        reporter.setPermissions(new LinkedHashSet<>(List.of(reportCreate)));
        when(roleMapper.selectByUserId(100L)).thenReturn(List.of(reporter));
        when(permissionMapper.selectByRoleId((short) 1)).thenReturn(List.of(reportCreate));
        UserProfile profile = new UserProfile();
        profile.setUserId(100L);
        profile.setDisplayName("张三");
        when(userProfileMapper.selectById(100L)).thenReturn(profile);

        var currentUser = authService.currentUser(100L);

        assertThat(currentUser.displayName()).isEqualTo("张三");
        assertThat(currentUser.permissions()).containsExactly("REPORT_CREATE");
        assertThat(currentUser.mustChangePassword()).isTrue();
    }

    /**
     * 构造首登未改密、tokenVersion=3 的账号。
     *
     * @param id 用户 ID
     * @param username 登录名
     * @return 账号
     */
    private UserAccount account(long id, String username) {
        UserAccount account = new UserAccount();
        account.setId(id);
        account.setUsername(username);
        account.setPasswordHash(PASSWORD_HASH);
        account.setStatus(AccountStatus.ACTIVE);
        account.setMustChangePassword(true);
        account.setTokenVersion(3);
        return account;
    }

    /**
     * 为成功路径准备角色、权限、token 与资料的 mock。
     *
     * @param userId 用户 ID
     */
    private void stubAuthorities(long userId) {
        reporter.setPermissions(new LinkedHashSet<>(List.of(reportCreate)));
        when(roleMapper.selectByUserId(userId)).thenReturn(List.of(reporter));
        when(permissionMapper.selectByRoleId((short) 1)).thenReturn(List.of(reportCreate));
        when(jwtUtil.generate(any(), anyList(), anyList())).thenReturn(new Token("token", "jti-1", NOW.plusSeconds(7200)));
        when(jwtUtil.ttlSeconds()).thenReturn(7200L);
        when(userProfileMapper.selectById(userId)).thenReturn(null);
    }
}

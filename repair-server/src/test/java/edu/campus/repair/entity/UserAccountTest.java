package edu.campus.repair.entity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * UserAccount 单元测试：登录失败/锁定状态与改密/禁用迁移（TC-auth-U-02、TC-auth-U-03 的账号状态部分）。
 */
class UserAccountTest {
    private static final Instant TEN = Instant.parse("2026-12-08T10:00:00Z");
    private static final Duration LOCK = Duration.ofMinutes(15);

    private UserAccount account;

    /**
     * 初始化账号 100。
     */
    @BeforeEach
    void setUp() {
        account = new UserAccount();
        account.setId(100L);
        account.setUsername("zhangsan");
        account.setTokenVersion(3);
        account.setMustChangePassword(true);
    }

    /**
     * 未达 5 次只累加计数，第 5 次锁定，锁定到期后解锁，成功登录清零。
     */
    @Test
    void fifthFailureLocksAndLockExpiresAtBoundary() {
        for (int attempt = 1; attempt <= 4; attempt++) {
            account.recordLoginFailure(5, LOCK, TEN);
        }
        assertThat(account.getFailedLoginCount()).isEqualTo(4);
        assertThat(account.getLockedUntil()).isNull();
        assertThat(account.isLocked(TEN)).isFalse();

        account.recordLoginFailure(5, LOCK, TEN);

        assertThat(account.getFailedLoginCount()).isEqualTo(5);
        assertThat(account.getLockedUntil()).isEqualTo(TEN.plus(LOCK));
        assertThat(account.isLocked(Instant.parse("2026-12-08T10:14:59.999Z"))).isTrue();
        assertThat(account.isLocked(Instant.parse("2026-12-08T10:15:00Z"))).isFalse();

        Instant successAt = Instant.parse("2026-12-08T10:15:01Z");
        account.recordLoginSuccess(successAt);

        assertThat(account.getFailedLoginCount()).isZero();
        assertThat(account.getLockedUntil()).isNull();
        assertThat(account.getLastLoginAt()).isEqualTo(successAt);
    }

    /**
     * 未锁定的失败计数在登录成功后清零。
     */
    @Test
    void successClearsFailuresBeforeLock() {
        for (int attempt = 1; attempt <= 4; attempt++) {
            account.recordLoginFailure(5, LOCK, TEN);
        }

        account.recordLoginSuccess(TEN);

        assertThat(account.getFailedLoginCount()).isZero();
        assertThat(account.getLockedUntil()).isNull();
    }

    /**
     * 改密、重置、禁用各自递增 tokenVersion；启用不递增，不恢复旧 token。
     */
    @Test
    void passwordAndStatusTransitions() {
        account.changePassword("newHash");
        assertThat(account.getPasswordHash()).isEqualTo("newHash");
        assertThat(account.isMustChangePassword()).isFalse();
        assertThat(account.getTokenVersion()).isEqualTo(4);

        account.resetPassword("initialHash");
        assertThat(account.getPasswordHash()).isEqualTo("initialHash");
        assertThat(account.isMustChangePassword()).isTrue();
        assertThat(account.getTokenVersion()).isEqualTo(5);

        account.disable();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.DISABLED);
        assertThat(account.isActive()).isFalse();
        assertThat(account.getTokenVersion()).isEqualTo(6);

        account.enable();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.isActive()).isTrue();
        assertThat(account.getTokenVersion()).isEqualTo(6);
    }
}

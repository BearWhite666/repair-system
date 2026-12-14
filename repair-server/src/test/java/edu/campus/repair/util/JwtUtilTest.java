package edu.campus.repair.util;

import edu.campus.repair.common.security.JwtAuthenticationException;
import edu.campus.repair.common.security.JwtClaims;
import edu.campus.repair.common.security.Token;
import edu.campus.repair.entity.UserAccount;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * JwtUtil 单元测试：令牌声明与有效期边界（TC-auth-U-03 的 JWT 部分）。
 */
class JwtUtilTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final Instant ISSUED_AT = Instant.parse("2026-12-08T10:00:00Z");

    /**
     * 构造在指定时刻工作的 JwtUtil。
     *
     * @param now 当前时刻
     * @return JwtUtil
     */
    private JwtUtil jwtUtilAt(Instant now) {
        return new JwtUtil(SECRET, 7200, "campus-repair", Clock.fixed(now, ZoneOffset.UTC));
    }

    /**
     * 构造用户 100。
     *
     * @param tokenVersion 失效版本
     * @param mustChangePassword 是否首登未改密
     * @return 用户
     */
    private UserAccount user(int tokenVersion, boolean mustChangePassword) {
        UserAccount user = new UserAccount();
        user.setId(100L);
        user.setTokenVersion(tokenVersion);
        user.setMustChangePassword(mustChangePassword);
        return user;
    }

    /**
     * 签发后可解析出完整 claims，有效期 2 小时。
     */
    @Test
    void parsesIssuedClaims() {
        Token token = jwtUtilAt(ISSUED_AT)
                .generate(user(3, true), List.of("REPORTER"), List.of("REPORT_CREATE", "TICKET_VIEW_SELF"));

        JwtClaims claims = jwtUtilAt(ISSUED_AT).parse(token.value());

        assertThat(claims.userId()).isEqualTo(100L);
        assertThat(claims.roles()).containsExactly("REPORTER");
        assertThat(claims.permissions()).containsExactly("REPORT_CREATE", "TICKET_VIEW_SELF");
        assertThat(claims.tokenVersion()).isEqualTo(3);
        assertThat(claims.mustChangePassword()).isTrue();
        assertThat(claims.jti()).isNotBlank();
        assertThat(token.jti()).isEqualTo(claims.jti());
        assertThat(claims.expiresAt()).isEqualTo(ISSUED_AT.plusSeconds(7200));
    }

    /**
     * 已改密用户的令牌携带其 tokenVersion 与首登标记。
     */
    @Test
    void carriesTokenVersionAndFirstLoginFlag() {
        Token token = jwtUtilAt(ISSUED_AT).generate(user(7, false), List.of("REPORTER"), List.of());

        JwtClaims claims = jwtUtilAt(ISSUED_AT).parse(token.value());

        assertThat(claims.tokenVersion()).isEqualTo(7);
        assertThat(claims.mustChangePassword()).isFalse();
    }

    /**
     * 到期前 1 秒仍可解析。
     */
    @Test
    void acceptsTokenUntilLastSecond() {
        Token token = jwtUtilAt(ISSUED_AT).generate(user(3, true), List.of("REPORTER"), List.of());

        JwtClaims claims = jwtUtilAt(Instant.parse("2026-12-08T11:59:59Z")).parse(token.value());

        assertThat(claims.userId()).isEqualTo(100L);
    }

    /**
     * JJWT 只在当前时刻晚于 exp 时判过期，到期时刻本身仍可解析。
     */
    @Test
    void acceptsTokenAtExpiryInstant() {
        Token token = jwtUtilAt(ISSUED_AT).generate(user(3, true), List.of("REPORTER"), List.of());

        JwtClaims claims = jwtUtilAt(Instant.parse("2026-12-08T12:00:00Z")).parse(token.value());

        assertThat(claims.userId()).isEqualTo(100L);
    }

    /**
     * 到期时刻之后 1 毫秒起解析失败。
     */
    @Test
    void rejectsTokenAfterExpiry() {
        Token token = jwtUtilAt(ISSUED_AT).generate(user(3, true), List.of("REPORTER"), List.of());

        assertThatThrownBy(() -> jwtUtilAt(Instant.parse("2026-12-08T12:00:00.001Z")).parse(token.value()))
                .isInstanceOf(JwtAuthenticationException.class);
    }

    /**
     * 翻转签名中的一个字节后解析失败。
     */
    @Test
    void rejectsTamperedToken() {
        Token token = jwtUtilAt(ISSUED_AT).generate(user(3, true), List.of(), List.of());
        String[] parts = token.value().split("\\.");
        byte[] signature = java.util.Base64.getUrlDecoder().decode(parts[2]);
        signature[0] ^= 0x01;
        String tampered = parts[0] + "." + parts[1] + "."
                + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(signature);

        assertThatThrownBy(() -> jwtUtilAt(ISSUED_AT).parse(tampered))
                .isInstanceOf(JwtAuthenticationException.class);
    }
}

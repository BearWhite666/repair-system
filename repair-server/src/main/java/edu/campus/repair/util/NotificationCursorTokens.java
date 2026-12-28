package edu.campus.repair.util;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 使用现有 JWT 库签发本人通知快照；通知票据与登录令牌的签发者分离。 */
@Component
public class NotificationCursorTokens {
    private static final int MAX_TOKEN_LENGTH = 1024;
    private final SecretKey key;
    private final String issuer;
    private final Clock clock;

    /** 使用项目配置的签名密钥，持久环境的所有服务节点验证相同合约。 */
    public NotificationCursorTokens(@Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.issuer:campus-repair}") String issuer, Clock clock) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer + "/notification-feed";
        this.clock = clock;
    }

    /** 验证后得到的签发水位和可选的翻页边界。 */
    public record Bounds(long through, Long before) { }

    /** 签发不可任意提高水位的标读快照或分页令牌。 */
    public String issue(long receiver, long through, Long before) {
        Instant now = clock.instant();
        var token = Jwts.builder().issuer(issuer).subject(Long.toString(receiver))
                .claim("kind", before == null ? "snapshot" : "page")
                .claim("through", Long.toString(through))
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(900)));
        if (before != null) {
            token.claim("before", Long.toString(before));
        }
        return token.signWith(key).compact();
    }

    /** 只承认本人、签名有效、未过期且用途一致的令牌。 */
    public Bounds read(String token, long receiver, boolean page) {
        try {
            if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
                throw invalid();
            }
            var claims = Jwts.parser().verifyWith(key).requireIssuer(issuer)
                    .clock(() -> Date.from(clock.instant())).requireSubject(Long.toString(receiver))
                    .require("kind", page ? "page" : "snapshot").build().parseSignedClaims(token).getPayload();
            long through = Long.parseLong(claims.get("through", String.class));
            Long before = page ? Long.parseLong(claims.get("before", String.class)) : null;
            if (through < 0 || (before != null && (before <= 0 || before > through))) {
                throw invalid();
            }
            return new Bounds(through, before);
        } catch (JwtException | IllegalArgumentException ex) {
            throw invalid();
        }
    }

    /** 不透露令牌所属账号、用途或验签细节。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "NOTICE_SNAPSHOT_INVALID", "通知列表已过期，请刷新后重试");
    }
}

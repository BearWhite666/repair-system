package edu.campus.repair.util;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 会话标读票据与登录、通知快照隔离；只签发实际返回的最高消息编号。 */
@Component
public class ChatCursorTokens {
    private final SecretKey key;
    private final String issuer;
    private final Clock clock;

    /** 所有应用实例使用同一签名配置校验服务端票据。 */
    public ChatCursorTokens(@Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.issuer:campus-repair}") String issuer, Clock clock) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer + "/chat-read";
        this.clock = clock;
    }

    /** 本次响应最多仅允许确认所返回的最后一条消息，签名15分钟有效。 */
    public String issue(long user, long ticket, long through) {
        var now = clock.instant();
        return Jwts.builder().issuer(issuer).subject(Long.toString(user))
                .claim("ticket", Long.toString(ticket)).claim("through", Long.toString(through))
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(900))).signWith(key).compact();
    }

    /** 只认可同一本人同一工单同一实际边界，不能伪造更高值。 */
    public void require(String token, long user, long ticket, long through) {
        try {
            if (token == null || token.isBlank() || token.length() > 1024 || through <= 0) {
                throw invalid();
            }
            Jwts.parser().verifyWith(key).requireIssuer(issuer).clock(() -> Date.from(clock.instant()))
                    .requireSubject(Long.toString(user)).require("ticket", Long.toString(ticket))
                    .require("through", Long.toString(through)).build().parseSignedClaims(token);
        } catch (JwtException | IllegalArgumentException ex) {
            throw invalid();
        }
    }

    /** 统一通用失败，无额外身份信息。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "CHAT_READ_TOKEN_INVALID", "会话已更新，请刷新后重试");
    }
}

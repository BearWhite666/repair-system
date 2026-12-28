package edu.campus.repair.util;

import edu.campus.repair.common.error.BizException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 会话标读签发边界的独立固定时钟验证。 */
class ChatCursorTokensTest {
    private static final String SECRET = "chat-cursor-test-0123456789abcdef0123456789";
    private static final Instant START = Instant.parse("2026-12-27T00:00:00Z");

    /** 本人同票同水位可重放，跨票、主体、未来水位均不可构造。 */
    @Test
    void tokenBindsExactUserTicketAndMessage() {
        ChatCursorTokens tokens = at(START);
        String token = tokens.issue(11, 22, 33);
        assertThatCode(() -> tokens.require(token, 11, 22, 33)).doesNotThrowAnyException();
        assertThatCode(() -> tokens.require(token, 11, 22, 33)).doesNotThrowAnyException();
        assertThatThrownBy(() -> tokens.require(token, 12, 22, 33)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> tokens.require(token, 11, 23, 33)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> tokens.require(token, 11, 22, 34)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> tokens.require(token + "forged", 11, 22, 33)).isInstanceOf(BizException.class);
    }

    /** 15分钟内有效，超过有效期直接拒绝而不读未来消息。 */
    @Test
    void expiredTokenCannotAdvanceCursor() {
        String token = at(START).issue(11, 22, 33);
        assertThatCode(() -> at(START.plusSeconds(899)).require(token, 11, 22, 33)).doesNotThrowAnyException();
        assertThatThrownBy(() -> at(START.plusSeconds(901)).require(token, 11, 22, 33)).isInstanceOf(BizException.class);
    }

    /** 使用相同密钥而时间独立的签发/验证器。 */
    private ChatCursorTokens at(Instant time) {
        return new ChatCursorTokens(SECRET, "test-chat", Clock.fixed(time, ZoneOffset.UTC));
    }
}

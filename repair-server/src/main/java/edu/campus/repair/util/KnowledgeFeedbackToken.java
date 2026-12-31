package edu.campus.repair.util;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 反馈短时凭据；不接收客户端自行声称的未命中或版本。 */
@Component
public class KnowledgeFeedbackToken {
    private static final Pattern CONTEXT_KEY = Pattern.compile("[A-Za-z0-9_:-]{1,64}");
    private static final Set<String> TOPICS = Set.of("LIGHTING", "NETWORK", "PLUMBING", "FURNITURE", "OTHER");
    private final SecretKeySpec key;
    private final Clock clock;

    /** 以域隔离派生知识反馈密钥，不接受普通用户 JWT 作为反馈凭据。 */
    public KnowledgeFeedbackToken(@Value("${app.jwt.secret}") String secret, Clock clock) {
        this.key = new SecretKeySpec(mac(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"),
                "repair:knowledge-feedback:v1"), "HmacSHA256");
        this.clock = clock;
    }

    /** 已验证的读取或未命中作用域，仅含脱敏主体和聚合字段。 */
    public record Scope(String subject, String context, Long faqId, Integer version, Long categoryId, String topic) {
    }

    /** 可复用的读取上下文，使前端重试或刷新不会重复计数。 */
    public String issue(long userId, String clientKey, Long faqId, Integer version, Long category, String topic) {
        String normalized = clientKey == null ? UUID.randomUUID().toString() : clientKey;
        if (!CONTEXT_KEY.matcher(normalized).matches()) {
            throw invalid();
        }
        String subject = subject(userId);
        String context = hash("context:" + subject + ":" + normalized + ":" + faqId + ":" + version + ":" + category);
        String body = String.join("|", subject, context, number(faqId), number(version), number(category),
                topic == null ? "-" : topic, Long.toString(clock.instant().plusSeconds(900).getEpochSecond()));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(body.getBytes(StandardCharsets.UTF_8))
                + "." + hash("token:" + body);
    }

    /** 校验签名、签发主体、有效期限及统一安全主题。 */
    public Scope parse(long actor, String token) {
        if (token == null || token.length() > 512) {
            throw invalid();
        }
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 2) {
                throw invalid();
            }
            String body = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(mac(key, "token:" + body), HexFormat.of().parseHex(parts[1]))) {
                throw invalid();
            }
            String[] fields = body.split("\\|", -1);
            if (fields.length != 7 || !subject(actor).equals(fields[0])
                    || clock.instant().getEpochSecond() >= Long.parseLong(fields[6])) {
                throw invalid();
            }
            Long faqId = nullableLong(fields[2]);
            Integer version = "-".equals(fields[3]) ? null : Integer.valueOf(fields[3]);
            String topic = "-".equals(fields[5]) ? null : fields[5];
            if (faqId == null ? version != null || !TOPICS.contains(topic) : version == null || topic != null) {
                throw invalid();
            }
            return new Scope(fields[0], fields[1], faqId, version, nullableLong(fields[4]), topic);
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
    }

    /** 幂等键也以域隔离摘要持久化，避免保存客户端误送身份信息。 */
    public String eventKey(Scope scope, String rawKey) {
        return hash("event:" + scope.subject() + ":" + rawKey);
    }

    /** 固定长度账户假名，不存原始账号。 */
    private String subject(long userId) {
        return hash("subject:" + userId);
    }

    /** 按用途前缀计算标准 HMAC。 */
    private String hash(String input) {
        return HexFormat.of().formatHex(mac(key, input));
    }

    /** 使用标准密码库，不复用实例的可变状态。 */
    private static byte[] mac(SecretKeySpec secret, String input) {
        try {
            Mac worker = Mac.getInstance("HmacSHA256");
            worker.init(secret);
            return worker.doFinal(input.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("知识反馈签名不可用", ex);
        }
    }

    /** 对可空数字编码。 */
    private String number(Number value) {
        return value == null ? "-" : value.toString();
    }

    /** 解析可空标识。 */
    private Long nullableLong(String field) {
        return "-".equals(field) ? null : Long.valueOf(field);
    }

    /** 不回显收到的凭据。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "KB_INVALID", "帮助反馈已过期或不可用，请重新打开");
    }
}

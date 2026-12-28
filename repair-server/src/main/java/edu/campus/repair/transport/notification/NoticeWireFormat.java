package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.NotificationDeliveryModels.Envelope;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** 显式 JSON 协议，不允许 Java 反序列化或拿业务正文构造消息。 */
final class NoticeWireFormat {
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9:_-]{1,96}");
    private static final Pattern TYPE = Pattern.compile("[A-Z][A-Z_0-9]{0,63}");
    private static final byte[] INVALID = "{\"schemaVersion\":0}".getBytes(StandardCharsets.UTF_8);
    private static final String ATTEMPT = "notice-attempt";

    private NoticeWireFormat() {
    }

    static boolean supported(Envelope value) {
        return value != null && value.schemaVersion() == 1 && value.receiverId() > 0 && value.ticketId() > 0
                && (value.caseId() == null || value.caseId() > 0)
                && value.eventKey() != null && KEY.matcher(value.eventKey()).matches()
                && value.type() != null && TYPE.matcher(value.type()).matches();
    }

    static String route(Envelope value) {
        return "notice." + value.type().toLowerCase(Locale.ROOT).replace('_', '.');
    }

    static Envelope read(ObjectMapper mapper, Message message) {
        if (message.getBody().length > 2048) {
            return null;
        }
        try {
            Envelope value = mapper.readValue(message.getBody(), Envelope.class);
            return supported(value) ? value : null;
        } catch (java.io.IOException ex) {
            return null;
        }
    }

    static int attempt(Message message) {
        Object value = message.getMessageProperties().getHeader(ATTEMPT);
        return value == null ? 0 : value instanceof Integer count && count >= 0 && count <= 3 ? count : -1;
    }

    static Message encode(ObjectMapper mapper, Envelope envelope, int attempts, String failureCode) {
        try {
            byte[] bytes = supported(envelope) ? mapper.writeValueAsBytes(envelope) : INVALID.clone();
            MessageProperties properties = new MessageProperties();
            properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            properties.setContentEncoding(StandardCharsets.UTF_8.name());
            properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            properties.setHeader(ATTEMPT, attempts);
            if (failureCode != null) {
                properties.setHeader("notice-failure", failureCode);
            }
            return new Message(bytes, properties);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("通知事件编码失败", ex);
        }
    }
}

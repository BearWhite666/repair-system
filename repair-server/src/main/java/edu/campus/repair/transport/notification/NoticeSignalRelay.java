package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.ChatModels.ChatChanged;
import edu.campus.repair.common.dto.NotificationFeedModels.FeedChanged;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

import static edu.campus.repair.config.NoticeAmqpConfiguration.SIGNAL;

/** AMQP 模式下把变更提示广播到各应用进程，不承担离线交付或聊天正文。 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.delivery.mode", havingValue = "AMQP")
public class NoticeSignalRelay {
    private final RabbitTemplate rabbit;
    private final NoticeSocketGateway gateway;
    private final ObjectMapper json;
    private final MeterRegistry meter;

    /** 只发布账号 ID 与 feed 版本；向浏览器只转发版本。 */
    public void send(FeedChanged event) {
        // 保持旧节点、旧队列中的 P1 信号结构完全兼容。
        publish(event);
    }

    /** 内部广播仅包括类型和接收账号；向浏览器转发时去掉内部账号标识。 */
    public void sendChat(ChatChanged event) {
        if (event.receiverId() > 0) {
            publish(Map.of("kind", "chat.changed", "receiverId", event.receiverId()));
        }
    }

    private void publish(Object event) {
        try {
            MessageProperties properties = new MessageProperties();
            properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            properties.setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT);
            rabbit.send(SIGNAL, "", new Message(json.writeValueAsBytes(event), properties));
        } catch (JsonProcessingException ex) {
            meter.counter("repair.notification.hint.dropped", "reason", "encoding").increment();
        }
    }

    /** 节点自己的匿名队列收到提示后，仅匹配本地本人连接。 */
    @RabbitListener(queues = "#{noticeSignalQueue.name}", ackMode = "AUTO")
    public void receive(Message message) {
        if (message.getBody().length > 512) {
            return;
        }
        try {
            JsonNode node = json.readTree(message.getBody());
            if (node == null || !node.isObject() || !positiveLong(node.path("receiverId"))) {
                return;
            }
            long receiverId = node.path("receiverId").longValue();
            if ("chat.changed".equals(node.path("kind").asText()) && node.size() == 2) {
                gateway.signalChat(receiverId);
            } else if (!node.has("kind") && node.size() == 2 && positiveLong(node.path("revision"))) {
                gateway.signal(receiverId, node.path("revision").longValue());
            } else {
                meter.counter("repair.notification.hint.dropped", "reason", "invalid").increment();
            }
        } catch (IOException ex) {
            meter.counter("repair.notification.hint.dropped", "reason", "invalid").increment();
        }
    }
    private static boolean positiveLong(JsonNode node) {
        return node.isIntegralNumber() && node.canConvertToLong() && node.longValue() > 0;
    }
}

package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.config.KnowledgeAmqpConfiguration;
import edu.campus.repair.service.KnowledgeIndexService;
import edu.campus.repair.service.KnowledgeIndexService.Claim;
import edu.campus.repair.service.KnowledgeIndexService.Envelope;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 复用既有发布确认能力，知识任务的租约和持久状态独立于通知。 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "notification.delivery.mode", havingValue = "AMQP")
public class KnowledgeIndexWorker {
    private final KnowledgeIndexService jobs;
    private final ConfirmedNoticePublisher publisher;
    private final ObjectMapper json;

    /** 定期补扫业务事务已提交的出箱；不要求进程在发布事务时持续在线。 */
    @Scheduled(fixedDelayString = "${knowledge.index.poll-ms:2000}")
    public void poll() {
        for (Claim claim : jobs.claim()) {
            try {
                MessageProperties props = new MessageProperties();
                props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                Message message = new Message(json.writeValueAsBytes(jobs.envelope(claim)), props);
                var result = publisher.send(KnowledgeAmqpConfiguration.EXCHANGE, KnowledgeAmqpConfiguration.ROUTE, message);
                if (result != ConfirmedNoticePublisher.Result.OK && result != ConfirmedNoticePublisher.Result.TIMEOUT) {
                    jobs.failed(claim, result.name());
                }
            } catch (IOException | RuntimeException ex) {
                log.warn("知识索引暂未发出，等待租约恢复 type={}", ex.getClass().getSimpleName());
            }
        }
    }

    /** 按数据库出箱复核载荷，错误消息不无限重投。 */
    @RabbitListener(queues = KnowledgeAmqpConfiguration.QUEUE)
    public void receive(Message message) {
        if (message.getBody().length > 512) {
            return;
        }
        try {
            jobs.consume(json.readValue(message.getBody(), Envelope.class));
        } catch (IOException ex) {
            log.warn("忽略无效知识索引消息");
        } catch (RuntimeException ex) {
            // 失败的数据库事务由同一出箱租约补发，不在 RabbitMQ 中形成热循环。
            throw new AmqpRejectAndDontRequeueException("知识索引暂不可用，等待出箱重试");
        }
    }
}

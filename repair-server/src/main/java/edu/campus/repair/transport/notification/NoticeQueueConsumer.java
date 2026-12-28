package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import edu.campus.repair.common.dto.NotificationDeliveryModels.Envelope;
import edu.campus.repair.service.NotificationDeliveryService;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static edu.campus.repair.config.NoticeAmqpConfiguration.DEAD;
import static edu.campus.repair.config.NoticeAmqpConfiguration.DEAD_ROUTE;
import static edu.campus.repair.config.NoticeAmqpConfiguration.PERSIST;
import static edu.campus.repair.config.NoticeAmqpConfiguration.RETRY_EXCHANGE;
import static edu.campus.repair.config.NoticeAmqpConfiguration.retryRoute;

/** 通知落库成功才 ACK；失败移交持久重试或最终死信，保持原业务事务不变。 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.delivery.mode", havingValue = "AMQP")
public class NoticeQueueConsumer {
    private static final int MAX_RETRIES = 3;
    private final NotificationDeliveryService delivery;
    private final ConfirmedNoticePublisher publisher;
    private final ObjectMapper json;
    private final MeterRegistry meters;

    /** 校验数据库原始事件再投递，重投已送达事件由数据库唯一键收敛。 */
    @RabbitListener(queues = PERSIST, ackMode = "MANUAL")
    public void consume(Message message, Channel channel) throws IOException {
        long tag = message.getMessageProperties().getDeliveryTag();
        Envelope envelope = NoticeWireFormat.read(json, message);
        int attempt = NoticeWireFormat.attempt(message);
        if (attempt < 0 || envelope == null) {
            quarantine(channel, tag, 0, "INVALID_EVENT");
            return;
        }

        boolean retained;
        boolean terminalPending;
        try {
            terminalPending = attempt >= MAX_RETRIES && delivery.terminalDeadPending(envelope);
            retained = terminalPending || delivery.consume(envelope);
        } catch (RuntimeException ex) {
            retry(channel, tag, envelope, attempt);
            return;
        }
        if (terminalPending) {
            nativeDeadLetter(channel, tag);
            return;
        }

        if (retained) {
            meter("delivered_or_duplicate");
            channel.basicAck(tag, false);
        } else {
            quarantine(channel, tag, attempt, "SOURCE_NOT_ACCEPTED");
        }
    }

    private void retry(Channel channel, long tag, Envelope envelope, int attempt) throws IOException {
        if (attempt >= MAX_RETRIES) {
            finishTerminal(channel, tag, envelope);
            return;
        }
        int next = attempt + 1;
        var result = publisher.send(RETRY_EXCHANGE, retryRoute(next), NoticeWireFormat.encode(json, envelope, next, null));
        if (result == ConfirmedNoticePublisher.Result.OK) {
            meter("retry");
            channel.basicAck(tag, false);
        } else {
            keepOriginal(channel, tag);
        }
    }

    private void finishTerminal(Channel channel, long tag, Envelope envelope) throws IOException {
        boolean recorded;
        try {
            recorded = delivery.deadLetter(envelope, "CONSUME_EXHAUSTED");
        } catch (RuntimeException ex) {
            meter("terminal_persist_failed");
            log.warn("通知终态写入暂不可用，原消息仍待重投 [{}]", ex.getClass().getSimpleName());
            keepOriginal(channel, tag);
            return;
        }
        if (recorded) {
            nativeDeadLetter(channel, tag);
        } else {
            // 其他消费者可能已成功提交，或旧险情已取消；不再复制死信。
            channel.basicAck(tag, false);
        }
    }

    private void nativeDeadLetter(Channel channel, long tag) throws IOException {
        // quorum 的 at-least-once DLX 在目标确认前保留原消息，避免应用先复制再 ACK 的双写窗口。
        channel.basicReject(tag, false);
        meter("dead_requested");
    }

    private void quarantine(Channel channel, long tag, int attempt, String code) throws IOException {
        // 不匹配的来源没有可信出箱行，隔离时只保留固定故障标记，不传播原始载荷。
        var result = publisher.send(DEAD, DEAD_ROUTE,
                NoticeWireFormat.encode(json, null, attempt, code));
        if (result == ConfirmedNoticePublisher.Result.OK) {
            meter("invalid_quarantined");
            channel.basicAck(tag, false);
        } else {
            keepOriginal(channel, tag);
        }
    }

    private void keepOriginal(Channel channel, long tag) throws IOException {
        meter("transfer_failed");
        // 目标队列未确认，原消息必须留下；固定等待防止即时 requeue 热循环。
        try {
            TimeUnit.SECONDS.sleep(2);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        if (channel.isOpen()) {
            channel.basicNack(tag, false, true);
        }
    }

    private void meter(String outcome) {
        meters.counter("repair.notification.consumer", "outcome", outcome).increment();
    }
}

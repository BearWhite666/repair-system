package edu.campus.repair.transport.notification;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 每条消息以 ACK 且无 mandatory return 为成功，超时属于未知而非明确成功。 */
@Component
@ConditionalOnProperty(name = "notification.delivery.mode", havingValue = "AMQP")
public class ConfirmedNoticePublisher {
    private final RabbitTemplate rabbit;
    private final MeterRegistry meters;
    private final long timeoutMs;

    /** 注入配置了 correlated confirm 和 mandatory return 的 RabbitTemplate。 */
    public ConfirmedNoticePublisher(RabbitTemplate rabbit, MeterRegistry meters,
            @Value("${notification.delivery.confirm-timeout-ms:3000}") long timeoutMs) {
        this.rabbit = rabbit;
        this.meters = meters;
        this.timeoutMs = timeoutMs;
    }

    /** 在数据库事务外发送并等待确定结果；撤销中断时恢复线程标志。 */
    public Result send(String exchange, String routingKey, Message message) {
        CorrelationData correlation = new CorrelationData();
        Result result;
        try {
            rabbit.send(exchange, routingKey, message, correlation);
            CorrelationData.Confirm confirm = correlation.getFuture().get(timeoutMs, TimeUnit.MILLISECONDS);
            result = correlation.getReturned() != null ? Result.UNROUTABLE : confirm.isAck() ? Result.OK : Result.NACK;
        } catch (TimeoutException ex) {
            result = Result.TIMEOUT;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            result = Result.INTERRUPTED;
        } catch (ExecutionException | AmqpException ex) {
            result = Result.UNAVAILABLE;
        }
        meters.counter("repair.notification.publisher.confirm", "status", result.name()).increment();
        return result;
    }

    /** 可观察的固定失败类；不会把代理异常正文、消息或凭据写入元数据。 */
    public enum Result {
        /** ACK 且可路由。 */
        OK,
        /** 代理拒绝。 */
        NACK,
        /** mandatory return。 */
        UNROUTABLE,
        /** 未按时收到回执。 */
        TIMEOUT,
        /** 发送期间应用停止或中断。 */
        INTERRUPTED,
        /** 连接或发送失败。 */
        UNAVAILABLE
    }
}

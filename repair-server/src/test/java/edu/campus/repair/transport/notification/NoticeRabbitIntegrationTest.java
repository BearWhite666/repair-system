package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.support.PipelineTestEnvironment;
import edu.campus.repair.common.dto.ChatModels.ChatChanged;
import edu.campus.repair.common.dto.NotificationDeliveryModels.Envelope;
import edu.campus.repair.common.dto.NotificationFeedModels.FeedChanged;
import edu.campus.repair.config.NoticeAmqpConfiguration;
import edu.campus.repair.mapper.NotificationOutboxMapper;
import edu.campus.repair.service.NotificationDeliveryService;
import edu.campus.repair.service.NotificationFeedService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static edu.campus.repair.config.NoticeAmqpConfiguration.DEAD;
import static edu.campus.repair.config.NoticeAmqpConfiguration.EVENTS;
import static edu.campus.repair.config.NoticeAmqpConfiguration.PERSIST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 仅在专用测试 vhost 运行真实 RabbitMQ 队列，数据库代理用于制造可控故障。 */
@org.junit.jupiter.api.Tag("rabbit")
class NoticeRabbitIntegrationTest {
    private static final String NAME_PREFIX = "repair-notice-it-transport-";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static CachingConnectionFactory connection;
    private static RabbitTemplate rabbit;
    private static RabbitAdmin admin;
    private static ConfirmedNoticePublisher publisher;

    @BeforeAll
    static void connect() {
        if (!"true".equals(PipelineTestEnvironment.required("NOTICE_TRANSPORT_IT_ENABLED"))) {
            throw new IllegalStateException("未启用隔离 RabbitMQ 测试");
        }
        String isolated = required("NOTICE_TRANSPORT_IT_VHOST");
        String runName = PipelineTestEnvironment.storage().getFileName().toString();
        String expectedVhost = NAME_PREFIX + runName.substring("test-pipeline-".length());
        if (!isolated.equals(expectedVhost) || !isolated.equals(required("NOTICE_TRANSPORT_IT_USERNAME"))) {
            throw new IllegalStateException("必须指定本任务的隔离 RabbitMQ vhost 与限权账号");
        }
        connection = new CachingConnectionFactory("127.0.0.1",
                PipelineTestEnvironment.port("NOTICE_TRANSPORT_IT_PORT", 5672));
        connection.setConnectionTimeout(2000);
        connection.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        connection.setPublisherReturns(true);
        connection.setVirtualHost(isolated);
        connection.setUsername(isolated);
        connection.setPassword(required("NOTICE_TRANSPORT_IT_PASSWORD"));
        rabbit = new RabbitTemplate(connection);
        rabbit.setMandatory(true);
        rabbit.setReceiveTimeout(8000);
        admin = new RabbitAdmin(connection);
        var topology = new NoticeAmqpConfiguration();
        topology.noticeDurableTopology(150, 250, 400).getDeclarables().forEach(item -> {
            if (item instanceof org.springframework.amqp.core.Exchange exchange) {
                admin.declareExchange(exchange);
            } else if (item instanceof org.springframework.amqp.core.Queue queue) {
                admin.declareQueue(queue);
            } else if (item instanceof org.springframework.amqp.core.Binding binding) {
                admin.declareBinding(binding);
            }
        });
        publisher = new ConfirmedNoticePublisher(rabbit, new SimpleMeterRegistry(), 2500);
    }

    @AfterAll
    static void cleanConnection() {
        if (connection != null) {
            connection.destroy();
        }
    }

    @Test
    void confirmsRoutedMessagesButRejectsUnroutableMandatoryReturns() {
        Envelope event = event("test:publisher:1");
        assertThat(publisher.send(EVENTS, "not.routable", NoticeWireFormat.encode(JSON, event, 0, null)))
                .isEqualTo(ConfirmedNoticePublisher.Result.UNROUTABLE);
        assertThat(publisher.send(EVENTS, NoticeWireFormat.route(event), NoticeWireFormat.encode(JSON, event, 0, null)))
                .isEqualTo(ConfirmedNoticePublisher.Result.OK);
        Message message = rabbit.receive(PERSIST);
        assertThat(message).isNotNull();
        assertThat(NoticeWireFormat.read(JSON, message)).isEqualTo(event);
    }

    @Test
    void transientPersistenceFailureReturnsThroughRealTtlQueue() {
        var delivery = mock(NotificationDeliveryService.class);
        Envelope event = event("test:retry:2");
        when(delivery.consume(event)).thenThrow(new IllegalStateException("simulated store timeout")).thenReturn(true);
        SimpleMessageListenerContainer listener = listen(delivery);
        try {
            assertThat(publisher.send(EVENTS, NoticeWireFormat.route(event), NoticeWireFormat.encode(JSON, event, 0, null)))
                    .isEqualTo(ConfirmedNoticePublisher.Result.OK);
            verify(delivery, timeout(8000).times(2)).consume(event);
        } finally {
            listener.destroy();
        }
        assertThat(rabbit.receive(PERSIST, 150)).isNull();
    }

    @Test
    void exhaustingThreeRetriesTransfersDeadBeforeConfirmingOriginalAndRejectsInvalidEnvelope() {
        var delivery = mock(NotificationDeliveryService.class);
        Envelope event = event("test:dead:3");
        when(delivery.consume(event)).thenThrow(new IllegalStateException("simulated store failure"));
        when(delivery.deadLetter(event, "CONSUME_EXHAUSTED")).thenReturn(true);
        SimpleMessageListenerContainer listener = listen(delivery);
        try {
            assertThat(publisher.send(EVENTS, NoticeWireFormat.route(event), NoticeWireFormat.encode(JSON, event, 0, null)))
                    .isEqualTo(ConfirmedNoticePublisher.Result.OK);
            Message dead = rabbit.receive(DEAD);
            assertThat(dead).isNotNull();
            assertThat(NoticeWireFormat.read(JSON, dead)).isEqualTo(event);
            assertThat(NoticeWireFormat.attempt(dead)).isEqualTo(3);
            assertDeadByBroker(dead);
            verify(delivery, timeout(5000)).deadLetter(event, "CONSUME_EXHAUSTED");
            verify(delivery, timeout(5000).times(4)).consume(any());
            assertThat(publisher.send(EVENTS, "notice.invalid", NoticeWireFormat.encode(JSON, null, 0, null)))
                    .isEqualTo(ConfirmedNoticePublisher.Result.OK);
            Message broken = rabbit.receive(DEAD);
            assertThat(broken).isNotNull();
            assertThat((String) broken.getMessageProperties().getHeader("notice-failure")).isEqualTo("INVALID_EVENT");
            assertThat(NoticeWireFormat.read(JSON, broken)).isNull();
        } finally {
            listener.destroy();
        }
    }

    @Test
    void terminalWriteFailureKeepsOriginalUntilDurableIntentAndOnlyOneDeadLetter() throws InterruptedException {
        var delivery = mock(NotificationDeliveryService.class);
        Envelope event = event("test:dead:intent:4");
        var source = new DriverManagerDataSource("jdbc:h2:mem:transport-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE dispatch_event(
                    event_key VARCHAR(96) NOT NULL, receiver_user_id BIGINT NOT NULL, ticket_id BIGINT NOT NULL,
                    event_type VARCHAR(32) NOT NULL, emergency_case_id BIGINT, schema_version INT NOT NULL,
                    state VARCHAR(16) NOT NULL, attempts INT NOT NULL, available_at TIMESTAMP, created_at TIMESTAMP,
                    lease_owner VARCHAR(96), lease_token VARCHAR(36), lease_until TIMESTAMP, failure_code VARCHAR(48),
                    PRIMARY KEY(event_key, receiver_user_id)
                )
                """);
        jdbc.update("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,schema_version,state,attempts)
                VALUES(?,?,?,?,1,'PUBLISHED',1)
                """, event.eventKey(), event.receiverId(), event.ticketId(), event.type());
        var transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        var realDelivery = new NotificationDeliveryService(new NotificationOutboxMapper(JdbcClient.create(source)),
                mock(NotificationFeedService.class), Clock.systemUTC(), transactions, new SimpleMeterRegistry());
        var first = new AtomicBoolean(true);
        var rolledBack = new CountDownLatch(1);
        when(delivery.consume(event)).thenThrow(new IllegalStateException("simulated persistence failure"));
        when(delivery.deadLetter(event, "CONSUME_EXHAUSTED")).thenAnswer(call -> {
            try {
                return transactions.execute(status -> {
                    boolean recorded = realDelivery.deadLetter(event, "CONSUME_EXHAUSTED");
                    if (first.getAndSet(false)) {
                        throw new IllegalStateException("simulated DB commit failure");
                    }
                    return recorded;
                });
            } catch (RuntimeException ex) {
                rolledBack.countDown();
                throw ex;
            }
        });

        SimpleMessageListenerContainer listener = listen(delivery);
        try {
            assertThat(publisher.send(EVENTS, NoticeWireFormat.route(event), NoticeWireFormat.encode(JSON, event, 0, null)))
                    .isEqualTo(ConfirmedNoticePublisher.Result.OK);
            assertThat(rolledBack.await(8, TimeUnit.SECONDS)).isTrue();
            assertThat(jdbc.queryForObject("SELECT state FROM dispatch_event", String.class)).isEqualTo("PUBLISHED");
            assertThat(rabbit.receive(DEAD, 300)).isNull();
            Message dead = rabbit.receive(DEAD);
            assertThat(dead).isNotNull();
            assertThat(NoticeWireFormat.read(JSON, dead)).isEqualTo(event);
            assertDeadByBroker(dead);
            assertThat(jdbc.queryForObject("SELECT state FROM dispatch_event", String.class)).isEqualTo("FAILED");
            assertThat(jdbc.queryForObject("SELECT failure_code FROM dispatch_event", String.class)).isEqualTo("CONSUME_EXHAUSTED");
            assertThat(rabbit.receive(DEAD, 300)).isNull();
            assertThat(rabbit.receive(PERSIST, 300)).isNull();
        } finally {
            listener.destroy();
            jdbc.execute("SHUTDOWN");
        }
    }

    @Test
    void redeliveryAfterCommittedTerminalIntentCannotReconsumeOrDuplicate() {
        var delivery = mock(NotificationDeliveryService.class);
        Envelope event = event("test:dead:pending:5");
        when(delivery.terminalDeadPending(event)).thenReturn(true);
        SimpleMessageListenerContainer listener = listen(delivery);
        try {
            assertThat(publisher.send(EVENTS, NoticeWireFormat.route(event), NoticeWireFormat.encode(JSON, event, 3, null)))
                    .isEqualTo(ConfirmedNoticePublisher.Result.OK);
            Message dead = rabbit.receive(DEAD);
            assertThat(dead).isNotNull();
            assertThat(NoticeWireFormat.read(JSON, dead)).isEqualTo(event);
            assertDeadByBroker(dead);
            verify(delivery, never()).consume(any());
            verify(delivery, never()).deadLetter(any(), any());
            assertThat(rabbit.receive(DEAD, 300)).isNull();
        } finally {
            listener.destroy();
        }
    }

    private void assertDeadByBroker(Message dead) {
        List<Map<String, ?>> deaths = dead.getMessageProperties().getXDeathHeader();
        assertThat(deaths).anySatisfy(entry -> {
            assertThat(entry.get("queue")).isEqualTo(PERSIST);
            assertThat(entry.get("reason")).isEqualTo("rejected");
        });
    }

    @Test
    void personalChatAndLegacyFeedHintsFanoutAcrossIndependentActualBrokerConnections() throws Exception {
        var second = new CachingConnectionFactory("127.0.0.1",
                PipelineTestEnvironment.port("NOTICE_TRANSPORT_IT_PORT", 5672));
        second.setConnectionTimeout(2000);
        second.setVirtualHost(required("NOTICE_TRANSPORT_IT_VHOST"));
        second.setUsername(required("NOTICE_TRANSPORT_IT_USERNAME"));
        second.setPassword(required("NOTICE_TRANSPORT_IT_PASSWORD"));
        var secondRabbit = new RabbitTemplate(second);
        var secondAdmin = new RabbitAdmin(second);
        var config = new NoticeAmqpConfiguration();
        Queue firstQueue = config.noticeSignalQueue();
        Queue secondQueue = config.noticeSignalQueue();
        declareEphemeral(admin, config, firstQueue);
        declareEphemeral(secondAdmin, config, secondQueue);
        var firstGateway = mock(NoticeSocketGateway.class);
        var secondGateway = mock(NoticeSocketGateway.class);
        var firstRelay = new NoticeSignalRelay(rabbit, firstGateway, JSON, new SimpleMeterRegistry());
        var secondRelay = new NoticeSignalRelay(secondRabbit, secondGateway, JSON, new SimpleMeterRegistry());
        try {
            firstRelay.sendChat(new ChatChanged(111L));
            Message firstChat = awaitEphemeralMessage(rabbit, firstQueue);
            Message secondChat = awaitEphemeralMessage(secondRabbit, secondQueue);
            assertThat(firstChat).isNotNull();
            assertThat(secondChat).isNotNull();
            var expected = JSON.readTree("{\"kind\":\"chat.changed\",\"receiverId\":111}");
            assertThat(JSON.readTree(firstChat.getBody())).isEqualTo(expected);
            assertThat(JSON.readTree(secondChat.getBody())).isEqualTo(expected);
            firstRelay.receive(firstChat);
            secondRelay.receive(secondChat);
            verify(firstGateway).signalChat(111L);
            verify(secondGateway).signalChat(111L);

            secondRelay.send(new FeedChanged(222L, 9007199254740993L));
            Message firstNotice = awaitEphemeralMessage(rabbit, firstQueue);
            Message secondNotice = awaitEphemeralMessage(secondRabbit, secondQueue);
            assertThat(firstNotice).isNotNull();
            assertThat(secondNotice).isNotNull();
            var legacy = JSON.readTree("{\"receiverId\":222,\"revision\":9007199254740993}");
            assertThat(JSON.readTree(firstNotice.getBody())).isEqualTo(legacy);
            assertThat(JSON.readTree(secondNotice.getBody())).isEqualTo(legacy);
            firstRelay.receive(firstNotice);
            secondRelay.receive(secondNotice);
            verify(firstGateway).signal(222L, 9007199254740993L);
            verify(secondGateway).signal(222L, 9007199254740993L);
        } finally {
            second.destroy();
            admin.deleteQueue(firstQueue.getName());
        }
    }

    private Message awaitEphemeralMessage(RabbitTemplate target, Queue queue) throws InterruptedException {
        // basic.get 不会创建后取消临时消费者，避免 auto-delete 信号队列在同一验证中提前消失。
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        Message found;
        do {
            found = target.execute(channel -> {
                var response = channel.basicGet(queue.getName(), true);
                return response == null ? null : new Message(response.getBody(), new org.springframework.amqp.core.MessageProperties());
            });
            if (found != null) {
                return found;
            }
            Thread.sleep(30);
        } while (System.nanoTime() < deadline);
        return null;
    }

    private void declareEphemeral(RabbitAdmin target, NoticeAmqpConfiguration config, Queue queue) {
        for (var item : config.noticeSignalTopology(queue).getDeclarables()) {
            if (item instanceof Exchange exchange) {
                target.declareExchange(exchange);
            }
        }
        target.declareQueue(queue);
        for (var item : config.noticeSignalTopology(queue).getDeclarables()) {
            if (item instanceof Binding binding) {
                target.declareBinding(binding);
            }
        }
    }

    private SimpleMessageListenerContainer listen(NotificationDeliveryService delivery) {
        NoticeQueueConsumer consumer = new NoticeQueueConsumer(delivery, publisher, JSON, new SimpleMeterRegistry());
        SimpleMessageListenerContainer listener = new SimpleMessageListenerContainer(connection);
        listener.setQueueNames(PERSIST);
        listener.setPrefetchCount(1);
        listener.setAcknowledgeMode(org.springframework.amqp.core.AcknowledgeMode.MANUAL);
        listener.setMessageListener((ChannelAwareMessageListener) consumer::consume);
        listener.start();
        return listener;
    }

    private static Envelope event(String key) {
        return new Envelope(1, key, 41L, 42L, "DISPATCH_ASSIGNED", null);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("缺少隔离测试配置：" + name);
        }
        return value;
    }
}

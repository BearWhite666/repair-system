package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.NoticeSocketTickets;
import edu.campus.repair.service.NoticeSocketTickets.Identity;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** 本节点 WebSocket 连接管理：首帧认证、本人提示、失效时关闭。 */
@Component
public class NoticeSocketGateway extends TextWebSocketHandler {
    private static final int FRAME_BYTES = 4096;
    private static final int AUTH_SECONDS = 5;
    private static final int RECHECK_SECONDS = 15;
    private final Semaphore capacity = new Semaphore(1024);
    private final ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor(job -> {
        Thread thread = new Thread(job, "notice-socket-monitor");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Client> clients = new ConcurrentHashMap<>();
    private final NoticeSocketTickets tickets;
    private final ObjectMapper json;
    private final Clock clock;

    /** 使用短票据服务和可控时钟管理连接。 */
    public NoticeSocketGateway(NoticeSocketTickets tickets, ObjectMapper json, Clock clock) {
        this.tickets = tickets;
        this.json = json;
        this.clock = clock;
    }

    /** 独立检查连接期限，避免账号数据库短时阻塞影响派单定时任务。 */
    @PostConstruct
    public void monitorConnections() {
        monitor.scheduleWithFixedDelay(this::sweep, 1, 1, TimeUnit.SECONDS);
    }

    /** 关闭本节点全部通知连接；客户端重连后从数据库补拉。 */
    @PreDestroy
    public void shutdown() {
        monitor.shutdownNow();
        clients.values().forEach(client -> close(client, CloseStatus.GOING_AWAY));
    }

    /** 未认证连接只能等待首帧，限制帧大小、握手时长及节点连接数。 */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        if (!capacity.tryAcquire()) {
            session.close(CloseStatus.SERVICE_OVERLOAD);
            return;
        }
        session.setTextMessageSizeLimit(FRAME_BYTES);
        clients.put(session.getId(), new Client(new ConcurrentWebSocketSessionDecorator(session, 3000, FRAME_BYTES * 4),
                clock.instant().plusSeconds(AUTH_SECONDS)));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        Client client = clients.get(session.getId());
        if (client == null) {
            return;
        }
        JsonNode frame;
        try {
            frame = json.readTree(message.getPayload());
            if (frame == null || !frame.isObject()) {
                throw new IllegalArgumentException("Invalid frame");
            }
        } catch (IllegalArgumentException | JsonProcessingException ex) {
            denyAndClose(client);
            return;
        }
        String type = frame.path("type").asText();
        if (client.identity == null) {
            evaluateAuthentication(client, type, frame.path("ticket").asText());
        } else if (!active(client)) {
            denyAndClose(client);
        } else if ("ping".equals(type)) {
            send(client, Map.of("type", "pong"));
        } else {
            // 本阶段服务端自动订阅本人，不接收客户端指定用户、工单或其他频道。
            send(client, Map.of("type", "error", "code", BizCode.FORBIDDEN.code()));
        }
    }

    /** 关闭时释放节点连接名额，活跃会话不会跨账号复用。 */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        remove(session.getId());
    }

    /** 出现写入或传输异常时移除坏连接，重连后由 HTTP 补偿。 */
    @Override
    public void handleTransportError(WebSocketSession session, Throwable ex) {
        Client client = clients.get(session.getId());
        if (client != null) {
            close(client, CloseStatus.SERVER_ERROR);
        }
    }

    /** 仅给当前有效的本人连接发送变化版本，不发通知正文、账号或工单数据。 */
    public void signal(long userId, long revision) {
        if (userId <= 0 || revision <= 0) {
            return;
        }
        signalPersonal(userId, Map.of("type", "notification.changed", "revision", Long.toString(revision)));
    }

    /** 个人聊天变更提示只表示需要重查授权内 HTTP 数据，不携带任何工单、消息或账号 ID。 */
    public void signalChat(long userId) {
        if (userId > 0) {
            signalPersonal(userId, Map.of("type", "chat.changed"));
        }
    }

    private void signalPersonal(long userId, Map<String, ?> frame) {
        for (Client client : clients.values()) {
            Identity identity = client.identity;
            if (identity != null && identity.userId() == userId) {
                if (!active(client)) {
                    denyAndClose(client);
                } else {
                    try {
                        send(client, frame);
                    } catch (IOException | RuntimeException ex) {
                        close(client, CloseStatus.SERVER_ERROR);
                    }
                }
            }
        }
    }

    /** 会话闲置时也检查首帧超时、原令牌撤销、锁定或过期。 */
    public void sweep() {
        Instant now = clock.instant();
        for (Client client : clients.values()) {
            Identity identity = client.identity;
            if (identity == null && !client.deadline.isAfter(now)
                    || identity != null && (!identity.expiresAt().isAfter(now)
                    || !client.nextCheck.isAfter(now) && !active(client))) {
                denyAndClose(client);
            }
        }
    }

    private void evaluateAuthentication(Client client, String type, String ticket) throws IOException {
        if (!"auth".equals(type) || !client.deadline.isAfter(clock.instant())) {
            denyAndClose(client);
            return;
        }
        Identity identity;
        try {
            identity = tickets.take(ticket);
        } catch (RuntimeException ex) {
            identity = null;
        }
        if (identity == null || !client.deadline.isAfter(clock.instant()) || !client.session.isOpen()) {
            denyAndClose(client);
            return;
        }
        send(client, Map.of("type", "auth.ok"));
        client.nextCheck = clock.instant().plusSeconds(RECHECK_SECONDS);
        client.identity = identity;
    }

    private boolean active(Client client) {
        try {
            boolean valid = tickets.isActive(client.identity);
            client.nextCheck = clock.instant().plusSeconds(RECHECK_SECONDS);
            return valid;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private void denyAndClose(Client client) {
        try {
            send(client, Map.of("type", "error", "code", BizCode.UNAUTHORIZED.code()));
        } catch (IOException | RuntimeException ex) {
            // 对端已断开时无需再发送错误信息。
        } finally {
            close(client, CloseStatus.POLICY_VIOLATION);
        }
    }

    private void send(Client client, Map<String, ?> frame) throws IOException {
        if (client.session.isOpen()) {
            client.session.sendMessage(new TextMessage(json.writeValueAsString(frame)));
        }
    }

    private void close(Client client, CloseStatus status) {
        try {
            if (client.session.isOpen()) {
                client.session.close(status);
            }
        } catch (IOException | RuntimeException ex) {
            // 网络断开时仍释放连接名额。
        } finally {
            remove(client.session.getId());
        }
    }

    private void remove(String id) {
        if (clients.remove(id) != null) {
            capacity.release();
        }
    }

    private static final class Client {
        private final WebSocketSession session;
        private final Instant deadline;
        private volatile Instant nextCheck;
        private volatile Identity identity;

        private Client(WebSocketSession session, Instant deadline) {
            this.session = session;
            this.deadline = deadline;
        }
    }
}

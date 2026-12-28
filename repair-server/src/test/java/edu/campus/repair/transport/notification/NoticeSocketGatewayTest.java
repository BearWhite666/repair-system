package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.service.NoticeSocketTickets;
import edu.campus.repair.service.NoticeSocketTickets.Identity;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NoticeSocketGatewayTest {
    private static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");
    private final Clock clock = mock(Clock.class);
    private final NoticeSocketTickets tickets = mock(NoticeSocketTickets.class);
    private final ObjectMapper json = new ObjectMapper();
    private final NoticeSocketGateway gateway = new NoticeSocketGateway(tickets, json, clock);

    @BeforeEach
    void clockNow() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    void appliesOnlyAuthenticatedReceiversAndRejectsCallerSelectedSubscription() throws Exception {
        WebSocketSession first = authenticate("first", 123L);
        WebSocketSession second = authenticate("second", 456L);
        WebSocketSession pending = session("pending");
        gateway.afterConnectionEstablished(pending);
        gateway.signal(123L, 9_007_199_254_740_993L);
        gateway.handleTextMessage(first, new TextMessage("{\"type\":\"subscribe\",\"receiverId\":456}"));

        ArgumentCaptor<TextMessage> frames = ArgumentCaptor.forClass(TextMessage.class);
        verify(first, times(3)).sendMessage(frames.capture());
        assertThat(json.readTree(frames.getAllValues().get(0).getPayload()).path("type").asText()).isEqualTo("auth.ok");
        var changed = json.readTree(frames.getAllValues().get(1).getPayload());
        assertThat(changed.path("type").asText()).isEqualTo("notification.changed");
        assertThat(changed.path("revision").isTextual()).isTrue();
        assertThat(changed.path("revision").asText()).isEqualTo("9007199254740993");
        assertThat(changed.size()).isEqualTo(2);
        var refused = json.readTree(frames.getAllValues().get(2).getPayload());
        assertThat(refused.path("code").asInt()).isEqualTo(40301);
        assertThat(refused.size()).isEqualTo(2);
        verify(second).sendMessage(any());
        verify(pending, never()).sendMessage(any());
    }

    @Test
    void requiresAuthenticationBeforeOtherFramesAndClosesExpiredHandshake() throws Exception {
        WebSocketSession early = session("early");
        gateway.afterConnectionEstablished(early);
        gateway.handleTextMessage(early, new TextMessage("{\"type\":\"ping\"}"));
        verify(early).close(CloseStatus.POLICY_VIOLATION);

        WebSocketSession late = session("late");
        gateway.afterConnectionEstablished(late);
        when(clock.instant()).thenReturn(NOW.plusSeconds(6));
        gateway.sweep();
        verify(late).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    void closesRevokedSessionBeforeItCanObserveAnotherHint() throws Exception {
        WebSocketSession revoked = authenticate("revoked", 34L);
        when(tickets.isActive(any())).thenReturn(false);
        gateway.signal(34L, 88L);
        verify(revoked).close(CloseStatus.POLICY_VIOLATION);
        ArgumentCaptor<TextMessage> frames = ArgumentCaptor.forClass(TextMessage.class);
        verify(revoked, times(2)).sendMessage(frames.capture());
        var denied = json.readTree(frames.getValue().getPayload());
        assertThat(denied.path("code").asInt()).isEqualTo(40101);
        assertThat(denied.has("revision")).isFalse();
    }

    @Test
    void chatHintHasNoBusinessIdentifiersAndReachesOnlyValidOwnSessionDevices() throws Exception {
        WebSocketSession first = authenticate("chat-first", 17L);
        WebSocketSession ownOtherTab = authenticate("chat-own-tab", 17L);
        WebSocketSession unrelated = authenticate("chat-unrelated", 18L);
        gateway.signalChat(17L);
        for (WebSocketSession target : new WebSocketSession[]{first, ownOtherTab}) {
            ArgumentCaptor<TextMessage> frames = ArgumentCaptor.forClass(TextMessage.class);
            verify(target, times(2)).sendMessage(frames.capture());
            var changed = json.readTree(frames.getValue().getPayload());
            assertThat(changed).isEqualTo(json.readTree("{\"type\":\"chat.changed\"}"));
        }
        verify(unrelated).sendMessage(any());

        when(tickets.isActive(any())).thenReturn(false);
        gateway.signalChat(17L);
        ArgumentCaptor<TextMessage> denied = ArgumentCaptor.forClass(TextMessage.class);
        verify(first, times(3)).sendMessage(denied.capture());
        assertThat(json.readTree(denied.getValue().getPayload()).path("code").asInt()).isEqualTo(40101);
        verify(first).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    void malformedOrUnknownFanoutPayloadCannotBecomeAValidChatOrLegacyNoticeHint() {
        NoticeSocketGateway target = mock(NoticeSocketGateway.class);
        var relay = new NoticeSignalRelay(mock(RabbitTemplate.class), target, json, new SimpleMeterRegistry());
        for (String frame : new String[]{
                "{\"kind\":\"chat.changed\",\"receiverId\":1,\"ticketId\":99}",
                "{\"kind\":\"unknown\",\"receiverId\":1,\"revision\":2}",
                "{\"kind\":\"chat.changed\",\"receiverId\":0}",
                "{\"kind\":\"chat.changed\",\"receiverId\":9223372036854775808}",
                "{\"kind\":\"chat.changed\",\"receiverId\":\"2\"}",
                "{\"receiverId\":1,\"revision\":0}",
                "null"}) {
            relay.receive(new Message(frame.getBytes(StandardCharsets.UTF_8), new MessageProperties()));
        }
        verifyNoInteractions(target);
    }

    private WebSocketSession authenticate(String key, long userId) throws Exception {
        WebSocketSession socket = session(key);
        Identity identity = new Identity(userId, key, 1, NOW.plusSeconds(100));
        when(tickets.take(key)).thenReturn(identity);
        when(tickets.isActive(identity)).thenReturn(true);
        gateway.afterConnectionEstablished(socket);
        gateway.handleTextMessage(socket, new TextMessage("{\"type\":\"auth\",\"ticket\":\"" + key + "\"}"));
        return socket;
    }

    private WebSocketSession session(String id) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        when(socket.isOpen()).thenReturn(true);
        return socket;
    }
}

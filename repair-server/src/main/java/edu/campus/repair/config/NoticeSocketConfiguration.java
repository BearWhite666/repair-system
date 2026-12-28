package edu.campus.repair.config;

import edu.campus.repair.transport.notification.NoticeSocketGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.URI;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 明确允许的浏览器来源，仅提供握手入口；业务身份仍由首帧票据确定。 */
@Configuration
@EnableWebSocket
public class NoticeSocketConfiguration implements WebSocketConfigurer {
    private final NoticeSocketGateway gateway;
    private final Set<String> origins;

    /** 加载开发或部署环境的精确 Origin 白名单，不支持通配符。 */
    public NoticeSocketConfiguration(NoticeSocketGateway gateway,
            @Value("${notification.websocket.allowed-origins:http://127.0.0.1:12636,http://localhost:12636}") String configured) {
        this.gateway = gateway;
        this.origins = Arrays.stream(configured.split(","))
                .map(String::strip).filter(value -> !value.isEmpty()).map(NoticeSocketConfiguration::validateOrigin)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** 注册仅供通知使用的同源 WebSocket 路径。 */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(gateway, "/ws").addInterceptors(new ExactOrigin(origins))
                .setAllowedOrigins(origins.toArray(String[]::new));
    }

    private static String validateOrigin(String value) {
        URI uri = URI.create(value);
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !uri.getPath().isEmpty() || !("https".equals(uri.getScheme())
                || ("http".equals(uri.getScheme()) && ("localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost()))))) {
            throw new IllegalArgumentException("通知 WebSocket Origin 必须为精确 HTTPS 来源或本机开发来源");
        }
        return value;
    }

    private record ExactOrigin(Set<String> origins) implements HandshakeInterceptor {
        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                WebSocketHandler handler, Map<String, Object> attributes) {
            String origin = request.getHeaders().getOrigin();
            if (origin == null || !origins.contains(origin) || request.getURI().getRawQuery() != null) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            return true;
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                WebSocketHandler handler, Exception ex) {
            // 连接身份在首帧建立，握手阶段不写入账号信息。
        }
    }
}

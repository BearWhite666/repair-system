package edu.campus.repair.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AssistantModels.AgentRequest;
import edu.campus.repair.common.dto.AssistantModels.AgentResult;
import edu.campus.repair.util.TraceIdUtil;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 诊断推理只允许显式启用的本机内网地址；不可用时由业务层降级。 */
@Component
public class AssistantAgentClient {
    private final ObjectMapper json;
    private final HttpClient client;
    private final URI endpoint;
    private final String token;
    private final Duration timeout;
    private final boolean enabled;

    /** 诊断开关独立于险情分流；默认不外发。 */
    public AssistantAgentClient(ObjectMapper json, @Value("${assistant.agent.enabled:false}") boolean enabled,
            @Value("${assistant.agent.port:18765}") int port, @Value("${REPAIR_AGENT_TOKEN:}") String token,
            @Value("${assistant.agent.timeout-ms:7000}") long timeoutMs) {
        if (port < 1 || port > 65535 || timeoutMs < 1 || timeoutMs > 8000) {
            throw new IllegalArgumentException("Invalid assistant loopback configuration");
        }
        this.json = json;
        this.enabled = enabled && !token.isBlank();
        this.token = token;
        this.endpoint = URI.create("http://127.0.0.1:" + port + "/internal/v1/assistant/turn");
        this.timeout = Duration.ofMillis(timeoutMs);
        this.client = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER)
                .proxy(ProxySelector.of(null)).build();
    }

    /** 有界请求，拒绝异常、超限和不符合契约的响应，不泄露底层信息。 */
    public AgentResult infer(AgentRequest input) {
        if (!enabled) {
            return null;
        }
        try {
            var request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .header("traceparent", "00-" + TraceIdUtil.current() + "-"
                            + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + "-00")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(input))).build();
            var task = client.sendAsync(request, info -> new BoundedBody());
            try {
                return read(task.get(timeout.toMillis(), TimeUnit.MILLISECONDS));
            } finally {
                if (!task.isDone()) {
                    task.cancel(true);
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    /** 只接受小型 JSON 对象，HTTP 响应必须完整接收后解析。 */
    private AgentResult read(HttpResponse<byte[]> response) {
        try {
            if (response.statusCode() != 200) {
                return null;
            }
            return json.readerFor(AgentResult.class).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(response.body());
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    /** 内存响应订阅器：在接收过程中限制总字节，超额立即取消 HTTP 订阅。 */
    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;

        /** 返回有界响应的完成状态。 */
        @Override
        public CompletionStage<byte[]> getBody() {
            return body;
        }

        /** 每次只申请一个分块。 */
        @Override
        public void onSubscribe(Flow.Subscription value) {
            if (subscription != null) {
                value.cancel();
                return;
            }
            subscription = value;
            body.whenComplete((ignored, failure) -> {
                if (failure != null) {
                    value.cancel();
                }
            });
            value.request(1);
        }

        /** 先验证剩余容量，再将分块加入响应。 */
        @Override
        public void onNext(List<ByteBuffer> chunks) {
            if (body.isDone()) {
                return;
            }
            for (ByteBuffer chunk : chunks) {
                if (chunk.remaining() > 65536 - bytes.size()) {
                    body.completeExceptionally(new IOException("Assistant response too large"));
                    return;
                }
                byte[] part = new byte[chunk.remaining()];
                chunk.get(part);
                bytes.writeBytes(part);
            }
            subscription.request(1);
        }

        /** 不将传输错误正文传给调用方。 */
        @Override
        public void onError(Throwable failure) {
            body.completeExceptionally(failure);
        }

        /** 仅完成后返回受限的响应体。 */
        @Override
        public void onComplete() {
            body.complete(bytes.toByteArray());
        }
    }
}

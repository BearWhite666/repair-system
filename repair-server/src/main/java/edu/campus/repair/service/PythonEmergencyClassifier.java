package edu.campus.repair.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.EmergencyModels.Result;
import edu.campus.repair.common.dto.EmergencyModels.Signal;
import edu.campus.repair.common.dto.EmergencyModels.Simulator;
import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Adapter for the loopback Python classifier in the isolated emergency environment. */
@Component
@Primary
@Profile("test & emergency-simulation")
@ConditionalOnProperty(name = "emergency.classifier", havingValue = "python")
public class PythonEmergencyClassifier implements Simulator {
    private final ObjectMapper json;
    private final HttpClient client;
    private final URI endpoint;
    private final String token;
    private final Duration timeout;

    /** Configure only a loopback service with an explicit, shared test token. */
    public PythonEmergencyClassifier(ObjectMapper json, @Value("${emergency.agent.port:18765}") int port,
                                     @Value("${REPAIR_AGENT_TOKEN:}") String token,
                                     @Value("${emergency.agent.timeout-ms:3500}") long timeoutMs) {
        if (port < 1 || port > 65535 || token.isBlank() || timeoutMs < 1) {
            throw new IllegalArgumentException("Invalid loopback emergency classifier settings");
        }
        this.json = json;
        this.endpoint = URI.create("http://127.0.0.1:" + port + "/v1/triage");
        this.token = token;
        this.timeout = Duration.ofMillis(timeoutMs);
        this.client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER).proxy(ProxySelector.of(null)).build();
    }

    /** Send only supported signal fields and fall back to human review on transport or protocol failures. */
    @Override
    public Result classify(Signal signal) {
        try {
            byte[] payload = json.writeValueAsBytes(Map.of("category", signal.categoryName(),
                    "siteOptions", List.of(), "description", signal.description()));
            var request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
            var response = awaitResponse(request);
            if (response.statusCode() != 200 || response.body().length > 65536) {
                return null;
            }
            var body = json.readTree(response.body());
            if (body == null || !"ok".equals(body.path("status").asText())) {
                return null;
            }
            var prediction = body.path("prediction");
            String route = prediction.path("route").asText();
            String summary = prediction.path("summary").asText();
            if (!prediction.path("summary").isTextual() || !("HAZARD".equals(route) || "REVIEW".equals(route))
                    || summary.isBlank() || summary.length() > 500 || "无法判断，待核查".equals(summary.trim())) {
                return null;
            }
            return new Result(route, summary);
        } catch (IOException | ExecutionException | TimeoutException failure) {
            return null;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** Bound the full request, including transfer of the local service response body. */
    private HttpResponse<byte[]> awaitResponse(HttpRequest request)
            throws InterruptedException, ExecutionException, TimeoutException {
        var result = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
        try {
            return result.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } finally {
            if (!result.isDone()) {
                result.cancel(true);
            }
        }
    }

    /** Use wall-clock time for actual local requests. */
    @Override
    public Instant now() {
        return Instant.now();
    }
}

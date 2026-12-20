package edu.campus.repair.service;

import edu.campus.repair.mapper.TicketMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 仅发送描述，目录校验后逐字段合并建议。 */
@Service
@RequiredArgsConstructor
public class RulePrefillService {
    private static final Pattern ROOM = Pattern.compile("\\d+(?:室|楼[东西南北]?侧?)");
    private static final Pattern ISSUE = Pattern.compile("灯|水|电|网络|椅|桌");
    private final TicketMapper tickets;
    private final ObjectMapper json;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    @Value("${report.ai.url:}")
    private String endpoint;
    @Value("${report.ai.token:}")
    private String token;

    /** 生成本地建议，外部服务不可用时始终返回可编辑结果。 */
    public Map<String, Object> suggest(String input) {
        String text = input == null ? "" : input.strip();
        ReportService.require(!text.isEmpty(), "DESCRIPTION_REQUIRED", "请先填写故障描述");
        ReportService.require(text.codePointCount(0, text.length()) <= 1000, "DESCRIPTION_TOO_LONG", "描述最多 1000 字");
        var categories = tickets.categories();
        var buildings = tickets.buildings();
        Map<String, Object> out = new LinkedHashMap<>();
        var issue = ISSUE.matcher(text);
        if (issue.find()) {
            String kind = switch (issue.group()) {
                case "灯" -> "照明";
                case "水", "电" -> "水电";
                case "网络" -> "网络";
                default -> "家具";
            };
            categories.stream().filter(c -> c.name().contains(kind)).findFirst().ifPresent(c -> out.put("categoryId", c.id()));
        }
        buildings.stream().filter(b -> text.contains(b.name())).max(Comparator.comparingInt(b -> b.name().length()))
                .ifPresent(b -> out.put("building", b.name()));
        var room = ROOM.matcher(text);
        if (room.find()) {
            out.put("room", room.group());
        }
        boolean danger = text.matches("(?s).*(冒烟|焦味|漏电|起火).*");
        if (!out.isEmpty() || danger) {
            out.put("priority", danger ? "HIGH" : text.contains("轻微") ? "LOW" : "NORMAL");
            out.put("title", text.substring(0, text.offsetByCodePoints(0, Math.min(30, text.codePointCount(0, text.length())))));
        }
        String source = out.isEmpty() ? "NONE" : "RULE";
        String reason = "AI_UNAVAILABLE";
        if (!endpoint.isBlank() && !token.isBlank()) {
            try {
                var request = HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofMillis(2500))
                        .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                        .header("traceparent", "00-" + java.util.UUID.randomUUID().toString().replace("-", "") + "-0000000000000001-01")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("description", text)))).build();
                var response = client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).get(2500, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (response.statusCode() == 200) {
                    reason = "AI_INVALID";
                    JsonNode node = json.readTree(response.body());
                    Map<String, String> valid = new LinkedHashMap<>();
                    categories.stream().filter(c -> c.id().equals(node.path("categoryId").asText())).findFirst()
                            .ifPresent(c -> valid.put("categoryId", c.id()));
                    buildings.stream().filter(b -> b.name().equals(node.path("building").asText())).findFirst()
                            .ifPresent(b -> valid.put("building", b.name()));
                    for (String field : List.of("priority", "room", "title")) {
                        JsonNode value = node.path(field);
                        String v = value.asText().strip();
                        if (value.isTextual() && !v.isEmpty() && v.codePointCount(0, v.length()) <= ("room".equals(field) ? 255 : 100)
                                && (!"priority".equals(field) || List.of("HIGH", "NORMAL", "LOW").contains(v))) {
                            valid.put(field, v);
                        }
                    }
                    if (!valid.isEmpty()) {
                        out.putAll(valid);
                        source = "AI";
                        reason = null;
                    }
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (java.util.concurrent.TimeoutException ex) {
                reason = "AI_TIMEOUT";
            } catch (java.util.concurrent.ExecutionException ex) {
                reason = ex.getCause() instanceof java.net.http.HttpTimeoutException ? "AI_TIMEOUT" : "AI_UNAVAILABLE";
            } catch (java.io.IOException | IllegalArgumentException ex) {
                reason = "AI_INVALID";
            }
        }
        out.put("source", source);
        out.put("matched", !"NONE".equals(source));
        out.put("degraded", reason != null);
        out.put("reason", reason);
        return out;
    }
}

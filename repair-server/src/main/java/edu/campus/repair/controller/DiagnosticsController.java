package edu.campus.repair.controller;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.DiagnosticsModels.Lookup;
import edu.campus.repair.common.dto.DiagnosticsModels.Receipt;
import edu.campus.repair.common.dto.DiagnosticsModels.Status;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.DiagnosticsService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 同源匿名可上报的最小错误入口；查询必须走管理员权限。 */
@RestController
public class DiagnosticsController {
    private static final int MAX_BYTES = 512;
    private static final Set<String> KEYS = Set.of("kind", "routeCode", "release");
    private final DiagnosticsService service;
    private final ObjectMapper json;
    private final Set<String> allowedOrigins;

    /** 本机前端默认受信，实际代理域由运维配置为完整 Origin。 */
    public DiagnosticsController(DiagnosticsService service, ObjectMapper json,
            @Value("${app.diagnostics.allowed-origins:http://127.0.0.1:12636,http://localhost:12636}") String origins) {
        this.service = service;
        this.json = json;
        this.allowedOrigins = Arrays.stream(origins.split(",")).map(String::strip).collect(Collectors.toUnmodifiableSet());
    }

    /** 单一受控端点，成功受理前不返回定位短码。 */
    @PostMapping(path = "/api/telemetry/client-errors", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<Receipt>> report(@AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        String site = request.getHeader("Sec-Fetch-Site");
        if (origin == null || !allowedOrigins.contains(origin) || site != null && !"same-origin".equals(site)) {
            throw new BizException(BizCode.FORBIDDEN, "TELEMETRY_ORIGIN", "不允许跨站上报");
        }
        JsonNode body = read(request);
        Receipt accepted = service.accept(actor, text(body, "kind"), text(body, "routeCode"), text(body, "release"));
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(accepted));
    }

    /** 根据完整定位编号查询，避免浏览器缓存敏感排障摘要。 */
    @GetMapping("/api/admin/diagnostics/lookup")
    public ResponseEntity<ApiResponse<Lookup>> lookup(@AuthenticationPrincipal CurrentUser user,
            @RequestParam(required = false) String code, @RequestParam(required = false) String traceId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.lookup(user, code, traceId)));
    }

    /** 查询数据源配置状态。 */
    @GetMapping("/api/admin/diagnostics/status")
    public ResponseEntity<ApiResponse<Status>> status(@AuthenticationPrincipal CurrentUser user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.status(user)));
    }

    /** 在反序列化前限制体积，拒绝额外字段、重复字段及尾随数据。 */
    private JsonNode read(HttpServletRequest request) {
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_BYTES + 1);
            if (bytes.length == 0 || bytes.length > MAX_BYTES) {
                throw invalid();
            }
            JsonNode body = json.readerFor(JsonNode.class).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readValue(bytes);
            if (!body.isObject() || body.size() < 2 || body.size() > 3) {
                throw invalid();
            }
            body.fieldNames().forEachRemaining(key -> {
                if (!KEYS.contains(key)) {
                    throw invalid();
                }
            });
            return body;
        } catch (IOException ex) {
            throw invalid();
        }
    }

    /** 只提取无嵌套内容的枚举字符串。 */
    private String text(JsonNode body, String name) {
        JsonNode value = body.get(name);
        if (value == null) {
            return null;
        }
        if (!value.isTextual() || value.textValue().length() > 32) {
            throw invalid();
        }
        return value.textValue();
    }

    /** 不回显任意原始上报内容。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "TELEMETRY_INVALID", "上报格式不正确");
    }
}

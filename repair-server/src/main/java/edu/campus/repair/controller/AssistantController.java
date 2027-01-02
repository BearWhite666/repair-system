package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AssistantModels.FaqSearchRequest;
import edu.campus.repair.common.dto.AssistantModels.DraftInput;
import edu.campus.repair.common.dto.AssistantModels.DraftReceipt;
import edu.campus.repair.common.dto.AssistantModels.ReportOptions;
import edu.campus.repair.common.dto.AssistantModels.Knowledge;
import edu.campus.repair.common.dto.AssistantModels.TurnRequest;
import edu.campus.repair.common.dto.AssistantModels.TurnResult;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.AssistantService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 报修人诊断入口，只返回临时建议，没有工单写操作。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/assistant")
public class AssistantController {
    private static final int MAX_BODY = 22 * 1024 * 1024;
    private final AssistantService service;
    private final ObjectMapper json;

    /** 在反序列化前限制总请求体；不把诊断描述放进 URL 或错误响应。 */
    @PostMapping(value = "/turn", consumes = "application/json")
    public ResponseEntity<ApiResponse<TurnResult>> turn(@AuthenticationPrincipal CurrentUser current,
            HttpServletRequest request) {
        service.authorize(current);
        if (request.getContentLengthLong() > MAX_BODY) {
            throw invalid();
        }
        TurnRequest input;
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_BODY + 1);
            if (bytes.length > MAX_BODY) {
                throw invalid();
            }
            input = json.readerFor(TurnRequest.class).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(bytes);
        } catch (IOException ex) {
            throw invalid();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.turn(current, request.getHeader("Authorization"), input, request.getLocalPort())));
    }

    /** 三项回环工具接口共享严格短期能力头和调用源地址约束。 */
    private String callbackGrant(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        var grants = Collections.list(request.getHeaders("X-Repair-Assistant-Grant"));
        if (!("127.0.0.1".equals(remote) || "::1".equals(remote)
                || "0:0:0:0:0:0:0:1".equals(remote)) || grants.size() != 1) {
            throw new BizException(BizCode.UNAUTHORIZED, "ASSISTANT_CALLBACK_DENIED", "助手工具不可用");
        }
        return grants.get(0);
    }

    /** 统一限定工具回调请求体，不接收未知字段、尾随内容或超长请求。 */
    private <T> T callbackBody(HttpServletRequest request, Class<T> type, int max) {
        try {
            byte[] bytes = request.getInputStream().readNBytes(max + 1);
            if (bytes.length > max) {
                throw invalid();
            }
            T input = json.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(bytes);
            if (input == null) {
                throw invalid();
            }
            return input;
        } catch (IOException ex) {
            throw invalid();
        }
    }

    /** 活动能力只读知识回调，不接受用户 JWT。 */
    @PostMapping(value = "/internal/faq-search", consumes = "application/json")
    public ResponseEntity<List<Knowledge>> faqSearch(HttpServletRequest request) {
        String grant = callbackGrant(request);
        FaqSearchRequest input = callbackBody(request, FaqSearchRequest.class, 1024);
        if (input.query() == null) {
            throw invalid();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.searchFaq(grant, input.query()));
    }

    /** 查询报修单当前选项，仅返回已核验不透明地点引用。 */
    @PostMapping(value = "/internal/report-options", consumes = "application/json")
    public ResponseEntity<ReportOptions> reportOptions(HttpServletRequest request) {
        String grant = callbackGrant(request);
        var input = callbackBody(request, java.util.Map.class, 64);
        if (!input.isEmpty()) {
            throw invalid();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getReportOptions(grant));
    }

    /** 生成认证会话内存草稿，不调用实际工单或附件接口。 */
    @PostMapping(value = "/internal/report-draft", consumes = "application/json")
    public ResponseEntity<DraftReceipt> reportDraft(HttpServletRequest request) {
        String grant = callbackGrant(request);
        DraftInput input = callbackBody(request, DraftInput.class, 8192);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.createReportDraft(grant, input));
    }

    /** 只能取消自己的当前登录会话，取消结果不创建工单。 */
    @DeleteMapping("/{sessionId}")
    public ResponseEntity<Void> cancel(@AuthenticationPrincipal CurrentUser current, HttpServletRequest request,
            @PathVariable String sessionId) {
        service.cancel(current, request.getHeader("Authorization"), sessionId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    /** 固定参数错误，避免图片和描述进入异常日志。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "ASSISTANT_INVALID", "诊断请求格式或大小无效");
    }
}

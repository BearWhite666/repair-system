package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AssistantModels.TurnRequest;
import edu.campus.repair.common.dto.AssistantModels.TurnResult;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.AssistantService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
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
                .body(ApiResponse.ok(service.turn(current, request.getHeader("Authorization"), input)));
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

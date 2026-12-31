package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.FaqDetail;
import edu.campus.repair.common.dto.KnowledgeModels.FeedbackRequest;
import edu.campus.repair.common.dto.KnowledgeModels.FeedbackResult;
import edu.campus.repair.common.dto.KnowledgeModels.SearchRequest;
import edu.campus.repair.common.dto.KnowledgeModels.SearchResult;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.FaqQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 帮助中心；统一鉴权和首登改密门禁，没有匿名或历史版本接口。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/faqs")
public class FaqController {
    private final FaqQueryService service;

    /** 为避免 URL 留痕，只从 JSON 接收搜索内容。 */
    @PostMapping("/search")
    public ResponseEntity<ApiResponse<SearchResult>> search(@AuthenticationPrincipal CurrentUser current,
            @RequestBody SearchRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.search(current.id(), request)));
    }

    /** 只返回当前版本，凭据不得跨会话缓存。 */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<FaqDetail>> detail(@AuthenticationPrincipal CurrentUser current,
            @PathVariable String id, @RequestParam(required = false) String contextKey) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.detail(current.id(), id, contextKey)));
    }

    /** 报修人明确触发的幂等统计；不触发建单。 */
    @PostMapping("/feedback")
    public ApiResponse<FeedbackResult> feedback(@AuthenticationPrincipal CurrentUser current,
            @RequestBody FeedbackRequest request) {
        return ApiResponse.ok(service.feedback(current.id(), request));
    }
}

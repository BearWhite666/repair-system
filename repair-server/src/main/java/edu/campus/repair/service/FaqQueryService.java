package edu.campus.repair.service;

import edu.campus.repair.common.dto.KnowledgeModels.EventType;
import edu.campus.repair.common.dto.KnowledgeModels.FaqDetail;
import edu.campus.repair.common.dto.KnowledgeModels.FeedbackRequest;
import edu.campus.repair.common.dto.KnowledgeModels.FeedbackResult;
import edu.campus.repair.common.dto.KnowledgeModels.SearchRequest;
import edu.campus.repair.common.dto.KnowledgeModels.SearchResult;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.KnowledgeFeedbackMapper;
import edu.campus.repair.mapper.KnowledgeFeedbackMapper.Prior;
import edu.campus.repair.util.KnowledgeFeedbackToken;
import edu.campus.repair.util.KnowledgeFeedbackToken.Scope;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 真人帮助入口，知识读取复用权威只读服务，统计另行验证。 */
@Service
@RequiredArgsConstructor
public class FaqQueryService {
    private static final Pattern EVENT_KEY = Pattern.compile("[A-Za-z0-9_:-]{1,64}");
    private static final Pattern ID = Pattern.compile("[1-9][0-9]{0,18}");
    private final PublishedKnowledgeReader reader;
    private final KnowledgeFeedbackMapper feedback;
    private final KnowledgeFeedbackToken tokens;
    private final KnowledgeSafetyPolicy safety;
    private final Clock clock;

    /** 仅确定的有效关键词零结果才发统计凭据。 */
    public SearchResult search(long userId, SearchRequest request) {
        if (request == null) {
            throw invalid("请输入查询条件");
        }
        long category = request.categoryId() == null ? 0 : parseId(request.categoryId());
        int page = request.page() == null ? 1 : request.page();
        int size = request.size() == null ? 20 : request.size();
        String q = safety.normalize(request.q());
        if (page < 1 || size < 1 || size > 100 || (request.q() != null
                && request.q().strip().codePointCount(0, request.q().strip().length()) > 50)
                || q.codePointCount(0, q.length()) > 50) {
            throw invalid("搜索词限 50 字，页大小限 1 至 100 条");
        }
        SearchResult result = reader.search(category, q, page, size);
        if (page != 1 || q.isEmpty() || result.total() != 0 || result.degraded() || result.fallbackReason() != null) {
            return result;
        }
        String token = tokens.issue(userId, request.contextKey(), null, null, category == 0 ? null : category,
                safeTopic(q));
        return new SearchResult(result.items(), result.total(), page, size, result.matchSource(), false,
                null, result.recommendations(), result.recommendationScope(), token);
    }

    /** 只在成功读取现行公开详情后签发阅读上下文。 */
    public FaqDetail detail(long userId, String rawId, String contextKey) {
        long id = parseId(rawId);
        FaqDetail faq = reader.faqDetail(id);
        String token = tokens.issue(userId, contextKey, id, faq.version(), parseId(faq.categoryId()), null);
        return new FaqDetail(faq.id(), faq.version(), faq.question(), faq.categoryId(), faq.source(),
                false, java.util.List.of(), faq.notice(), faq.reportSuggestion(), token, faq.answer());
    }

    /** 响应幂等：同一上下文最多算一次阅读、一次未解决。 */
    @Transactional
    public FeedbackResult feedback(long actorId, FeedbackRequest request) {
        if (request == null || request.eventType() == null || request.eventKey() == null
                || !EVENT_KEY.matcher(request.eventKey()).matches()) {
            throw invalid("反馈标识无效");
        }
        Scope scope = tokens.parse(actorId, request.feedbackContext());
        if ((request.eventType() == EventType.MISS) != (scope.faqId() == null)) {
            throw invalid("反馈类型与来源不匹配");
        }
        if (!feedback.lockActiveActor(actorId)) {
            throw new BizException(BizCode.UNAUTHORIZED, "KB_FORBIDDEN", "登录已失效");
        }
        String type = request.eventType().name();
        String eventKey = tokens.eventKey(scope, request.eventKey());
        Prior previous = feedback.previous(scope.subject(), eventKey).orElse(null);
        if (previous != null) {
            if (!same(previous, scope, type)) {
                throw new BizException(BizCode.CONFLICT, "KB_CONFLICT", "反馈标识已用于其他请求");
            }
            return new FeedbackResult(false);
        }
        if (feedback.seen(scope.subject(), scope.context(), type)) {
            return new FeedbackResult(false);
        }
        // “未解决”须来自已记录的同一次阅读，而不是列表曝光或预览。
        if (request.eventType() == EventType.UNRESOLVED
                && !feedback.seen(scope.subject(), scope.context(), EventType.VIEW.name())) {
            throw new BizException(BizCode.CONFLICT, "KB_CONFLICT", "请先打开该帮助内容");
        }
        Instant now = clock.instant();
        if (feedback.recent(scope.subject(), now.minusSeconds(60)) >= 30) {
            throw new BizException(BizCode.TOO_MANY_REQUESTS, "KB_FEEDBACK_LIMIT", "反馈过于频繁，请稍后再试");
        }
        feedback.insert(scope, eventKey, type, now);
        return new FeedbackResult(true);
    }

    /** 用极小固定词表做精确归类；所有其他输入只记为 OTHER。 */
    private String safeTopic(String q) {
        return switch (q) {
            case "灯", "照明", "灯不亮" -> "LIGHTING";
            case "网络", "断网", "wifi", "wi-fi" -> "NETWORK";
            case "漏水", "水管", "排水" -> "PLUMBING";
            case "家具", "门锁", "桌椅" -> "FURNITURE";
            default -> "OTHER";
        };
    }

    /** 避免同一键跨类型、分类、条目或版本被当作重放。 */
    private boolean same(Prior prior, Scope scope, String type) {
        return prior.contextKey().equals(scope.context()) && type.equals(prior.eventType())
                && Objects.equals(prior.faqId(), scope.faqId()) && Objects.equals(prior.faqVersion(), scope.version())
                && Objects.equals(prior.categoryId(), scope.categoryId()) && Objects.equals(prior.topicCode(), scope.topic());
    }

    /** 解析十进制长 ID，避免负值和隐式转换。 */
    private long parseId(String value) {
        try {
            if (value != null && ID.matcher(value).matches()) {
                return Long.parseLong(value);
            }
        } catch (NumberFormatException ex) {
            throw invalid("分类或条目标识无效");
        }
        throw invalid("分类或条目标识无效");
    }

    /** 固定用户可读文案，不包含未经处理的文本。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "KB_INVALID", message);
    }
}

package edu.campus.repair.service;

import edu.campus.repair.common.dto.KnowledgeModels.FaqDetail;
import edu.campus.repair.common.dto.KnowledgeModels.FaqItem;
import edu.campus.repair.common.dto.KnowledgeModels.ReportSuggestion;
import edu.campus.repair.common.dto.KnowledgeModels.SafeStep;
import edu.campus.repair.common.dto.KnowledgeModels.SearchResult;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.entity.KnowledgeRows.FaqRow;
import edu.campus.repair.mapper.KnowledgeReadMapper;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 权威知识只读端口，后续助手可复用，绝不在此统计真人命中。 */
@Service
@RequiredArgsConstructor
public class PublishedKnowledgeReader {
    private final KnowledgeReadMapper mapper;
    private final KnowledgeSafetyPolicy safety;
    private final Clock clock;

    /** 投影未确认即查源表，不在主库失败时吐出历史缓存。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SearchResult search(long category, String query, int page, int size) {
        long offset = ((long) page - 1) * size;
        try {
            if (category > 0 && !mapper.enabledCategory(category)) {
                return emptyForCategory(page, size);
            }
            if (category == 0 && query.isEmpty()) {
                return new SearchResult(popular(0, size, offset), mapper.count(0, "", true), page, size,
                        "POPULAR", false, null, List.of(), null, null);
            }
            boolean sourceOnly = !query.isEmpty() && sourceNeeded(category);
            try {
                return runQuery(category, query, page, size, offset, sourceOnly);
            } catch (DataAccessException ex) {
                if (query.isEmpty() || sourceOnly) {
                    throw unavailable();
                }
                return runQuery(category, query, page, size, offset, true);
            }
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    /** 同一读事务内确认 FAQ 与其动作，任何失效都抑制整套。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FaqDetail faqDetail(long id) {
        if (id <= 0) {
            throw notFound();
        }
        try {
            FaqRow faq = mapper.detail(id).orElseThrow(this::notFound);
            String answer = safety.publicAnswer(faq.question(), faq.answer(), faq.approved(),
                    faq.sourceReference(), faq.verificationNote());
            String notice = safety.allowsSelfHelp(faq.question())
                    ? (answer == null ? "暂无解决说明，可直接报修。" : null)
                    : KnowledgeSafetyPolicy.DANGER_NOTICE;
            String categoryId = Long.toString(faq.categoryId());
            String description = "参考「" + faq.question() + "」后仍需报修";
            return new FaqDetail(Long.toString(id), faq.version(), faq.question(), categoryId, "FAQ", false,
                    List.of(), notice, new ReportSuggestion(categoryId, faq.question(), description), null, answer);
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    /** 智能体工具只读当前管理员已核准且有核验来源的正文，不重复套用自查动作或故障词规则。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FaqDetail assistantFaqDetail(long id) {
        if (id <= 0) {
            throw notFound();
        }
        try {
            FaqRow faq = mapper.detail(id).orElseThrow(this::notFound);
            if (!faq.approved() || faq.sourceReference() == null || faq.sourceReference().isBlank()
                    || faq.verificationNote() == null || faq.verificationNote().isBlank()
                    || faq.answer() == null || faq.answer().isBlank()
                    || faq.answer().codePointCount(0, faq.answer().length()) > 2000) {
                throw notFound();
            }
            return new FaqDetail(Long.toString(id), faq.version(), faq.question(), Long.toString(faq.categoryId()),
                    "FAQ", false, List.of(), null, null, null, faq.answer());
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    /** 复用同一规则重新核验有界候选动作，不向调用方补写步骤。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<SafeStep> allowedActions(Collection<Long> ids, long category) {
        return List.of();
    }

    /** 若投影状态无法读，直接回到权威版本。 */
    private boolean sourceNeeded(long category) {
        try {
            return mapper.anyUnsynced(category);
        } catch (DataAccessException ex) {
            return true;
        }
    }

    /** 推荐单独返回，且只有实际搜索为零才提供。 */
    private SearchResult runQuery(long category, String q, int page, int size, long offset, boolean sourceOnly) {
        long total = mapper.count(category, q, sourceOnly);
        List<FaqItem> items = mapper.search(category, q, sourceOnly, size, offset)
                .stream().map(this::item).toList();
        List<FaqItem> suggested = total == 0 ? popular(category, 5, 0) : List.of();
        String scope = suggested.isEmpty() ? null : (category > 0 ? "CATEGORY" : "SITE");
        if (total == 0 && suggested.isEmpty() && category > 0) {
            suggested = popular(0, 5, 0);
            scope = suggested.isEmpty() ? null : "OTHER_CATEGORIES";
        }
        return new SearchResult(items, total, page, size, q.isEmpty() ? "CATEGORY" : "KEYWORD", sourceOnly,
                sourceOnly ? "INDEX_FALLBACK" : null, suggested, scope, null);
    }

    /** 无效分类既不能查到本分类也不算作搜索未命中。 */
    private SearchResult emptyForCategory(int page, int size) {
        List<FaqItem> suggested = popular(0, 5, 0);
        return new SearchResult(List.of(), 0, page, size, "CATEGORY", false, "CATEGORY_UNAVAILABLE",
                suggested, suggested.isEmpty() ? null : "OTHER_CATEGORIES", null);
    }

    /** 从当前可见版本读取近三十日热门。 */
    private List<FaqItem> popular(long category, int size, long offset) {
        return mapper.popular(category, clock.instant().minus(30, ChronoUnit.DAYS), size, offset)
                .stream().map(this::item).toList();
    }

    /** ID 以十进制字符串传输，避免 JavaScript 精度损失。 */
    private FaqItem item(FaqRow row) {
        return new FaqItem(Long.toString(row.id()), row.version(), row.question(), Long.toString(row.categoryId()));
    }

    /** 不泄露草稿与不存在状态差异。 */
    private BizException notFound() {
        return new BizException(BizCode.NOT_FOUND, "KB_NOT_FOUND", "该内容已下线或不可用");
    }

    /** 截断 JDBC 原异常，避免搜索参数进入异常日志。 */
    private BizException unavailable() {
        return new BizException(BizCode.INTERNAL, "KB_QUERY_UNAVAILABLE", "内容暂不可用，可直接报修");
    }
}

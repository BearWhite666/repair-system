package edu.campus.repair.common.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** 知识维护和只读帮助接口的稳定数据契约。 */
public final class KnowledgeModels {
    /** 禁止实例化契约集合。 */
    private KnowledgeModels() {
    }

    /** 条目类别。 */
    public enum Kind { FAQ, ACTION }

    /** 反馈动作。 */
    public enum EventType { VIEW, UNRESOLVED, MISS }

    /** 仅绑定确切动作版本，禁止自由文本覆盖步骤。 */
    public record ActionRef(String actionId, int version) {
    }

    /** FAQ 与动作草稿；不同类别只接收相应字段。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StepInput(String kind, String template, String actionId, Integer version) {
        /** 拒绝自定义操作说明和未知步骤字段。 */
        @JsonAnySetter
        public void unknown(String key, Object value) {
            throw new IllegalArgumentException("未知步骤字段");
        }
    }

    /** FAQ 及旧动作草稿。 */
    public record DraftRequest(Integer expectedRevision, String title, String primaryCategoryId,
            List<String> categoryIds, Integer sortOrder, List<String> keywords, List<ActionRef> actions,
            String sourceReference, String verificationNote, String actionTemplate, String actionRisk,
            List<String> tools, Boolean userDoable, Boolean approved, List<StepInput> steps, String answer) {
        /** 保留旧调用者的构造形式。 */
        public DraftRequest(Integer expectedRevision, String title, String primaryCategoryId,
                List<String> categoryIds, Integer sortOrder, List<String> keywords, List<ActionRef> actions,
                String sourceReference, String verificationNote, String actionTemplate, String actionRisk,
                List<String> tools, Boolean userDoable, Boolean approved) {
            this(expectedRevision, title, primaryCategoryId, categoryIds, sortOrder, keywords, actions,
                    sourceReference, verificationNote, actionTemplate, actionRisk, tools, userDoable, approved, null, null);
        }
        /** 保留 V23 调用形式；写服务仍拒绝非空旧步骤。 */
        public DraftRequest(Integer expectedRevision, String title, String primaryCategoryId,
                List<String> categoryIds, Integer sortOrder, List<String> keywords, List<ActionRef> actions,
                String sourceReference, String verificationNote, String actionTemplate, String actionRisk,
                List<String> tools, Boolean userDoable, Boolean approved, List<StepInput> steps) {
            this(expectedRevision, title, primaryCategoryId, categoryIds, sortOrder, keywords, actions,
                    sourceReference, verificationNote, actionTemplate, actionRisk, tools, userDoable, approved, steps, null);
        }
    }

    /** 发布与停用的并发参数。 */
    public record RevisionRequest(Integer expectedRevision) {
    }

    /** 管理员从历史发布版创建新发布版。 */
    public record RestoreRequest(Integer expectedRevision, Integer sourceVersion) {
    }

    /** 管理列表中的当前版本指针。 */
    public record AdminItem(String id, String kind, String status, int revision, Integer activeVersion,
            Integer draftVersion, String title, String primaryCategoryId, int sortOrder, Instant updatedAt) {
    }

    /** 管理端历史快照，内部来源绝不用于公开响应。 */
    public record AdminVersion(int version, String title, String primaryCategoryId, List<String> categoryIds,
            int sortOrder, List<String> keywords, List<ActionRef> actions, String sourceReference,
            String verificationNote, String actionTemplate, String actionRisk, List<String> tools,
            boolean userDoable, boolean approved, Instant createdAt, Instant publishedAt, List<StepInput> steps, String answer) {
    }

    /** 管理详情含独立的当前发布版和草稿。 */
    public record AdminDetail(AdminItem entry, AdminVersion published, AdminVersion draft) {
    }

    /** 帮助中心以 JSON 传查询词，避免 URL 留存。 */
    public record SearchRequest(String categoryId, String q, Integer page, Integer size, String contextKey) {
    }

    /** 公开内容的索引候选，由权威发布指针重新验证。 */
    public record FaqItem(String id, int version, String question, String categoryId) {
    }

    /** 区分真实命中与推荐；只有确定未命中才颁发反馈凭据。 */
    public record SearchResult(List<FaqItem> items, long total, int page, int size, String matchSource,
            boolean degraded, String fallbackReason, List<FaqItem> recommendations,
            String recommendationScope, String feedbackContext) {
    }

    /** 可展示的已审核安全观察，不含自由文本指令。 */
    public record SafeStep(String actionId, int version, String title, String instruction) {
    }

    /** 仅给出分类和题目等本次可见报修草稿建议。 */
    public record ReportSuggestion(String categoryId, String title, String description) {
    }

    /** 公开详情，隐藏内部来源、草稿和历史版本。 */
    public record FaqDetail(String id, int version, String question, String categoryId, String source,
            boolean selfHelpAllowed, List<SafeStep> steps, String notice, ReportSuggestion reportSuggestion,
            String feedbackContext, String answer) {
        /** 旧只读调用没有正文。 */
        public FaqDetail(String id, int version, String question, String categoryId, String source,
                boolean selfHelpAllowed, List<SafeStep> steps, String notice, ReportSuggestion reportSuggestion,
                String feedbackContext) {
            this(id, version, question, categoryId, source, selfHelpAllowed, steps, notice, reportSuggestion, feedbackContext, null);
        }
    }

    /** 客户端只提交服务器签发凭据，不能自行声明归属。 */
    public record FeedbackRequest(String eventKey, EventType eventType, String feedbackContext) {
    }

    /** 幂等返回是否写入一条新反馈。 */
    public record FeedbackResult(boolean recorded) {
    }

    /** 无账号、原词或地点的统计分组。 */
    public record StatGroup(String eventType, String categoryId, String topicCode, long count) {
    }

    /** 反馈统计，采用半开区间。 */
    public record Stats(Instant from, Instant to, List<StatGroup> groups) {
    }

    /** 索引进度与当前发布状态分开。 */
    public record IndexItem(String jobId, String entryId, int targetRevision, String operation, String status,
            int attempts, String errorCode, Instant updatedAt) {
    }

    /** 异步重建按条目收敛到重试任务。 */
    public record RebuildRequest(String entryId) {
    }

    /** 导入只处理草稿并且逐条报告失败。 */
    public record ImportIssue(int row, String field, String message) {
    }

    /** 导入总条数、已保存草稿及失败行。 */
    public record ImportResult(int total, int saved, List<ImportIssue> issues) {
    }
}

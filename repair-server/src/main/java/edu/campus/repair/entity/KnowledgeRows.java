package edu.campus.repair.entity;

import java.time.Instant;

/** 知识库持久化内部对象，不直接序列化给请求方。 */
public final class KnowledgeRows {
    /** 禁止实例化持久化对象集合。 */
    private KnowledgeRows() {
    }

    /** 线上、草稿和投影指针各自独立。 */
    public record Entry(long id, String kind, String lifecycle, int revision, int latestVersion,
            Integer activeVersion, Integer draftVersion, Integer projectionRevision, long primaryCategoryId,
            String normalizedName, Long draftCategoryId, String draftNormalizedName, int sortOrder,
            Instant createdAt, Instant updatedAt) {
    }

    /** 不可变快照，使用 activeVersion 决定可见性。 */
    public record Version(long entryId, int version, String title, String normalizedTitle, long primaryCategoryId,
            int sortOrder, String sourceReference, String verificationNote, String actionTemplate, String actionRisk,
            String toolsUsed, boolean userDoable, boolean approved, long authorId, Instant createdAt,
            Instant publishedAt, String answer) {
    }

    /** FAQ 的有序动作绑定。 */
    public record Reference(long actionId, int actionVersion) {
    }

    /** FAQ 版本的有序步骤：内联模板或旧引用。 */
    public record SnapshotStep(Long actionId, Integer actionVersion, String inlineTemplate) {
    }

    /** 可见且满足当前权限的步骤行，步骤位置来自版本快照。 */
    public record PublicStep(int stepOrder, String inlineTemplate, Long actionId, Integer actionVersion,
            String actionTemplate, String actionRisk, String toolsUsed, boolean userDoable, boolean approved) {
    }

    /** 回源后才可作为公开搜索项。 */
    public record FaqRow(long id, int version, String question, long categoryId, String answer,
            boolean approved, String sourceReference, String verificationNote) {
    }

    /** 公开详情单语句内同时读取的当前动作与绑定。 */
    public record PublicAction(long actionId, int actionVersion, String actionTemplate, String actionRisk,
            String toolsUsed, boolean userDoable, boolean approved) {
    }

    /** 持久任务状态与租约。 */
    public record IndexJob(long id, long entryId, int targetRevision, String operation, String status, int attempts,
            String traceId, Instant nextAttemptAt, String leaseToken, Instant leaseUntil, String errorCode,
            Instant updatedAt) {
    }

    /** 汇总项仅含可公开的分类键。 */
    public record StatRow(String eventType, Long categoryId, String topicCode, long total) {
    }
}

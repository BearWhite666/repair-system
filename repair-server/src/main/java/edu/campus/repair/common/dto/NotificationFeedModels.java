package edu.campus.repair.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** 个人站内通知的接口模型；所有 ID 与版本在 JSON 中使用字符串。 */
public final class NotificationFeedModels {
    /** 工具类不实例化。 */
    private NotificationFeedModels() {
    }

    /** 通知行；可能因权限变化不再提供工单标题或可跳转目标。 */
    public record Notice(String id, String eventKey, String type, Instant createdAt, Instant readAt,
            String ticketId, String caseId, String targetKind, String createdSeq, String ticketNo, String title,
            @JsonInclude(JsonInclude.Include.NON_NULL) String decisionReason) { }

    /** 同一收件人的有序变化；重开补报按同 ID 的 CREATED 作用于客户端快照。 */
    public record Change(String revision, String kind, String noticeId, String readThroughSeq, Notice notice, String hiddenCreatedSeq) { }

    /** 本人通知快照或后续页。 */
    public record Feed(List<Notice> items, int unread, String cursor, String snapshotToken, String nextPageToken,
            boolean dismissalEnabled, int readCount, boolean readGenerationEnabled, boolean chatEnabled) { }

    /** 增量页；过期或无法认识的游标需重新取快照。 */
    public record Changes(List<Change> items, int unread, String nextCursor, boolean hasMore, boolean resetRequired, int readCount) { }

    /** 全部已读只影响签发快照范围内的记录。 */
    public record ReadAll(int affected, int unread, String cursor) { }

    /** 隐去本人已读通知不修改未读数，返回服务器权威计数及本次版本。 */
    public record Dismissal(int affected, int unread, int readCount, String cursor) { }

    /** 数据库提交后供通知传输层广播的提示；未提交事件不推送。 */
    public record FeedChanged(long receiverId, long revision) { }
}

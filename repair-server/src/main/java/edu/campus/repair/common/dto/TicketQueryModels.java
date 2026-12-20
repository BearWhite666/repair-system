package edu.campus.repair.common.dto;

import java.time.Instant;

/** 工单读取投影。 */
public final class TicketQueryModels {
    /** 防止实例化。 */
    private TicketQueryModels() { }

    /** 从认证主体派生的范围。 */
    public record Scope(long uid, boolean admin, boolean reporter, boolean worker) { }

    /** 已验证的分页条件。 */
    public record Filter(int page, int size, long offset, String status, Long categoryId, Instant from, Instant to) { }

    /** 本人历史分类。 */
    public record Option(String id, String name) { }

    /** 工单摘要及详情扩展。 */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Row(String id, String ticketNo, String title, String building, String room, String categoryId,
            String categoryName, String priority, String status, Instant createdAt, String description,
            Instant slaDeadline, String assigneeName) { }

    /** 公开事件。 */
    public record Event(String action, String fromStatus, String toStatus, Instant createdAt, String actorName, String remark) { }
}

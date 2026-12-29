package edu.campus.repair.common.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 工单评价和内部回访的 API 数据，不返回原始审计内容。 */
public final class TicketReviewData {
    private TicketReviewData() { }

    /** 保存后不可编辑的评分与真实完工维修人。 */
    public record Review(String id, String ticketId, int score, String comment, Instant createdAt,
            String repairWorkerId) { }

    /** 详情中展示已有评价或对报修人解释为何暂不可评价。 */
    public record Availability(Review review, boolean canReview, String reason) { }

    /** 仅管理员可读取的低分回访及处理结果。 */
    public record Followup(String id, String ticketId, String ticketNo, String title, int score,
            String comment, String repairWorkerId, Instant reviewCreatedAt, Instant createdAt, String status,
            int version, String handledBy, Instant handledAt, String result) { }

    /** 回访分页。 */
    public record FollowupPage(List<Followup> rows, long total) { }

    /** 按实际评价汇总；没有评价时均分为 null。 */
    public record Summary(long ratedCount, BigDecimal averageScore, Map<Integer, Long> distribution) { }
}

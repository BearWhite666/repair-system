package edu.campus.repair.common.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 管理员看板的只读查询协议。 */
public final class DashboardModels {
    private DashboardModels() { }

    /** 已校验的上海自然日区间及工单维度。 */
    public record Filter(LocalDate from, LocalDate to, Long categoryId, String buildingCode, Long workerId) { }

    /** 一张工单的最小统计投影，无报修人和原始描述。 */
    public record Ticket(String number, String category, String building, String worker, String status,
                         boolean overdue, Instant created, Instant completed, Instant repaired, Integer score) { }

    /** 下拉选项；字典标识保持字符串精度。 */
    public record Option(String value, String label) { }

    /** 可用筛选维度。 */
    public record Options(List<Option> categories, List<Option> buildings, List<Option> workers) { }

    /** 分类、日期或星级的数量。 */
    public record Count(String label, long count) { }

    /** 所有指标对应唯一工单；无样本均值为 null。 */
    public record Overview(long total, long pending, long processing, long confirming, long completedToday, long overdue,
                           Double avgProcessingHours, Double satisfaction, List<Count> categories,
                           List<Count> trend, List<Count> ratings) { }
}

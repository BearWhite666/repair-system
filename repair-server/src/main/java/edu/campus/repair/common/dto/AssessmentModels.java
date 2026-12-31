package edu.campus.repair.common.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** 考核与看板共用的只读查询数据。 */
public final class AssessmentModels {
    private AssessmentModels() { }

    /** 日期为 UTC 半开区间；分类、楼栋和人员筛选均为精确值。 */
    public record Filter(Instant start, Instant end, Long category, String building, Long worker, String keyword) { }

    /** 人员信息仅包括界面与导出需要的公开业务标识。 */
    public record Worker(long id, String displayName, String employeeNo) { }

    /** 每人每张工单的派单与超时去重计数。 */
    public record Dispatch(long worker, long assigned, long samples, long overdue) { }

    /** 完工工单、被退回工单及有真实起点的完工轮次耗时。 */
    public record Completion(long worker, long completed, long reworked, long timed, BigDecimal micros) { }

    /** 真实评分样本与星级总和。 */
    public record Ratings(long worker, long count, long sum) { }

    /** 不可计算的比例、时长、星级与综合分均为 null，而不是零。 */
    public record Row(String workerId, String workerName, String employeeNo, long assignedCount, long completedCount,
            long slaSampleCount, long overdueCount, BigDecimal overdueRate, long reworkCount, BigDecimal reworkRate,
            long reviewCount, BigDecimal satisfaction, long timedRounds, BigDecimal avgProcessingHours,
            BigDecimal score) { }

    /** 固定顺序的人员分页；工单事件在页内合并。 */
    public record Page(List<Row> items, long total, int page, int pageSize) { }
}

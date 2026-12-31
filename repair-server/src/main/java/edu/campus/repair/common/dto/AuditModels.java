package edu.campus.repair.common.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 审计查询接口使用的有界模型。 */
public final class AuditModels {
    /** 禁止实例化模型容器。 */
    private AuditModels() {
    }

    /** 已完成范围和类型校验的数据库过滤器。 */
    public record Filter(Instant from, Instant to, Long actorId, String actorName, String action, String resourceType,
                         Long resourceId, String result, String traceId) {
    }

    /** 列表安全摘要；旧记录没有快照时使用空字段。 */
    public record Summary(String id, Instant occurredAt, String actorKind, String actorId, String action,
                          String resourceType, String resourceId, String result, String traceId, String actorDisplayName) {
    }

    /** 详情安全摘要；仅显示经白名单二次检查的前后投影。 */
    public record Detail(String id, Instant occurredAt, String actorKind, String actorId, String action,
                         String resourceType, String resourceId, String result, String traceId, String actorDisplayName,
                         List<String> roleSnapshot, String reasonCode, Map<String, Object> before, Map<String, Object> after) {
    }

    /** 分页结果。 */
    public record Page(List<Summary> rows, long total, int page, int size) {
    }
}

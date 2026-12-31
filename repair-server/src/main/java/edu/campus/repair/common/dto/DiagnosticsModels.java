package edu.campus.repair.common.dto;

import edu.campus.repair.common.dto.AuditModels.Summary;
import java.time.Instant;
import java.util.List;

/** 固定枚举、时间和定位编号组成的诊断模型。 */
public final class DiagnosticsModels {
    /** 禁止实例化模型容器。 */
    private DiagnosticsModels() {
    }

    /** 服务端已持久化的上报凭证。 */
    public record Receipt(String code, String traceId) { }

    /** 管理员可查看的最小错误摘要。 */
    public record ErrorSummary(String kind, String routeCode, Instant occurredAt) { }

    /** 同一追踪编号下可用的基础诊断数据。 */
    public record Lookup(String traceId, List<Summary> auditRows, List<ErrorSummary> clientErrors,
                         List<ErrorSummary> serverErrors, String logStatus, String traceStatus) { }

    /** 各数据源状态，不含地址或密钥。 */
    public record Status(String auditStatus, String logStatus, String traceStatus) { }

    /** 由已处理的服务端异常发出，不承载异常原文。 */
    public record ServerError(String traceId) { }
}

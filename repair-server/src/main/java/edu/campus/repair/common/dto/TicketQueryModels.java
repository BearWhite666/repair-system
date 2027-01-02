package edu.campus.repair.common.dto;

import java.time.Instant;
import java.util.List;
import edu.campus.repair.common.dto.ChatModels.Photograph;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.annotation.JsonInclude;

/** 工单读取投影。 */
public final class TicketQueryModels {
    /** 防止实例化。 */
    private TicketQueryModels() { }

    /** 从认证主体派生的范围。 */
    public record Scope(long uid, boolean admin, boolean reporter, boolean worker, boolean production,
            Instant reviewCutoff) { }

    /** 已验证的分页条件。 */
    public record Filter(int page, int size, long offset, String status, Long categoryId, Instant from, Instant to, String bucket) { }

    /** 管理员目录使用独立筛选，不改变报修人或维修工的查询约定。 */
    public record ManagementFilter(Filter paging, String keyword, String exception, Instant now,
                                   String metric, String buildingCode, Long workerId, String categoryName) { }

    /** 管理员目录仅返回摘要与有记录依据的异常标识。 */
    public record ManagementRow(String id, String ticketNo, String title, String building, String room,
            String categoryId, String categoryName, String priority, String status, Instant createdAt,
            String assigneeName, boolean rework, boolean overdue) { }

    /** 管理员详情包括真实处理记录，始终不提供聊天能力。 */
    public record ManagementDetail(Detail ticket, List<Event> timeline,
            boolean rework, boolean overdue, boolean dispatchable, boolean reassignable,
            @JsonInclude(JsonInclude.Include.NON_NULL) SlaEscalation slaEscalation) { }

    /** 管理员只读的超时处置摘要，不返回内部责任人快照。 */
    public record SlaEscalation(Instant detectedAt, String decision, String reasonCode, Instant decidedAt) { }

    /** 本人历史分类。 */
    public record Option(String id, String name) { }

    /** 可核实的最终完工日志与实际维修人。 */
    public record ReviewCompletion(long logId, long worker) { }

    /** 工单摘要及详情扩展。 */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Row(String id, String ticketNo, String title, String building, String room, String categoryId,
            String categoryName, String priority, String status, Instant createdAt, String description,
            Instant slaDeadline, String assigneeName, Integer version, String emergencyPhase,
            String emergencyCaseId, Integer emergencyCaseVersion, Instant repairCompletedAt,
            Instant confirmationDueAt, Instant confirmedAt, String confirmationMethod,
            Boolean canConfirm, Boolean confirmationPaused, Boolean collaborator, Boolean pendingReview) { }

    /** 详情扩展仅序列化授权原报修图和聊天可用能力，摘要列表保持原形状。 */
    public record Detail(@JsonUnwrapped Row row, String reporterName, List<Photograph> photographs, boolean chatAvailable,
            boolean repairEvidenceEnabled) { }

    /** 内部日志投影，ID用于每轮证据精确关联而不是向外暴露内部编号。 */
    public record EventData(long id, String action, String fromStatus, String toStatus, Instant createdAt,
            String actorName, String remark, String repairNote) { }

    /** 完成日志真实可选说明和同一轮绑定的现场照片。 */
    public record RepairEvidence(String note, List<Photograph> photographs) { }

    /** 公开事件；仅真实存在且有权限的完成资料才新增证据字段，旧记录形状保持。 */
    public record Event(String action, String fromStatus, String toStatus, Instant createdAt, String actorName, String remark,
            @JsonInclude(JsonInclude.Include.NON_NULL) RepairEvidence repairEvidence,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<InventoryModels.MaterialView> materials) { }
}

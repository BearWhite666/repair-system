package edu.campus.repair.common.dto;

import java.time.Instant;
import java.util.List;

/** 转派与协办使用独立申请状态，公开编号用字符串保留精度。 */
public final class TaskRequestModels {
    /** 仅提供数据合同。 */
    private TaskRequestModels() { }

    /** 已指派工单供当前操作者办理，不包含报修人联系方式。 */
    public record Ticket(String id, String ticketNo, String title, String building, String room,
            String categoryName, String status, int version, String workerId, String workerName) { }

    /** 一次申请与其审核结果，当前可见性必须由服务另行判断。 */
    public record Request(String id, String ticketId, String ticketNo, String title, String requesterId,
            String requesterName, String targetId, String targetName, int ticketVersion,
            String type, String status, String reason, String decisionReason, Instant createdAt) { }

    /** 可选择人员的实时能力与当前负载；审批还会在锁内重验。 */
    public record Candidate(String id, String name, int load, int maxLoad, boolean canTransfer,
            boolean canCollaborate) { }

    /** 对照现有负责人及目标当前的在岗、技能与负载，不把失效对象描述为合规。 */
    public record WorkerSnapshot(String name, boolean onDuty, boolean skillMatch, long load, int maxLoad) { }

    /** 单票办理详情；允许意见不再有效时仍阅览申请，但不能通过。 */
    public record Assignment(Ticket ticket, Request request, List<Candidate> candidates,
            WorkerSnapshot currentWorker, WorkerSnapshot requestedWorker) { }

    /** 当前负责人发起人员变更。 */
    public record Submit(Integer version, String type, String targetId, String reason) { }

    /** 管理员确认超限时看到的目标在办数和自动派单上限。 */
    public record LoadConfirmation(Integer load, Integer maxLoad) { }

    /** 管理员通过或驳回时必须携带看过的工单版本。 */
    public record Decision(Integer version, Boolean approved, String reason, LoadConfirmation confirmedLoad) { }

    /** 管理员直接改派，原因与目标均必须填写。 */
    public record Reassign(Integer version, String targetId, String reason, LoadConfirmation confirmedLoad) { }

    /** 当前负责人把任务退回待派。 */
    public record ReturnTask(Integer version, String reason) { }

    /** 绑定已上传资料，只记录协办过程，不改变工单状态。 */
    public record Evidence(Integer version, String note, List<String> photoIds) { }

    /** 成功后的实际工单状态与版本。 */
    public record Result(String status, int version) { }
}

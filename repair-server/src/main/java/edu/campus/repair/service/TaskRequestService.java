package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TaskRequestModels.Assignment;
import edu.campus.repair.common.dto.TaskRequestModels.Candidate;
import edu.campus.repair.common.dto.TaskRequestModels.Decision;
import edu.campus.repair.common.dto.TaskRequestModels.Evidence;
import edu.campus.repair.common.dto.TaskRequestModels.Reassign;
import edu.campus.repair.common.dto.TaskRequestModels.Request;
import edu.campus.repair.common.dto.TaskRequestModels.Result;
import edu.campus.repair.common.dto.TaskRequestModels.ReturnTask;
import edu.campus.repair.common.dto.TaskRequestModels.Submit;
import edu.campus.repair.common.dto.TaskRequestModels.Ticket;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.mapper.FileAttachmentMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.TaskRequestMapper;
import edu.campus.repair.mapper.WorkerTaskCompletionMapper;
import java.io.IOException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 负责人变更、协办及调度审批；通知与状态原子写入，不依赖即时网络投递。 */
@Service
@Profile("!emergency-simulation")
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
public class TaskRequestService {
    private static final Set<String> WORKING = Set.of("ASSIGNED", "PROCESSING");
    private static final Set<String> TYPES = Set.of("TRANSFER", "COLLABORATE");
    private static final String PENDING = "PENDING_APPROVAL";
    private final TaskRequestMapper requests;
    private final WorkerTaskCompletionMapper completion;
    private final ProductionEmergencyMapper emergencies;
    private final DispatchRepository repository;
    private final DispatchService dispatch;
    private final ApplicationEventPublisher events;
    private final FileAttachmentMapper files;
    private final FileStorageService storage;

    /** 只给真正负责人自己的最新申请与当前合规候选。 */
    public Assignment worker(CurrentUser user, long ticketId) {
        requireWorker(user);
        if (!completion.activeWorker(user.id())) {
            throw denied();
        }
        Ticket ticket = own(ticketId, user.id());
        var latest = requests.latest(ticketId, user.id());
        return assignment(ticket, latest, WORKING.contains(ticket.status()) ? candidates(ticket) : List.of());
    }

    /** 按类型读取审核队列；没有权限无法查询其它申请。 */
    public PageResult<Request> approvalQueue(CurrentUser user, String type, int page, int size) {
        requireAdmin(user);
        if (type != null && !TYPES.contains(type)) {
            throw invalid("申请类型无效");
        }
        long offset = offset(page, size);
        return new PageResult<>(requests.requests(type, size, offset), requests.requestCount(type), page, size);
    }

    /** 直接改派只显示还在处理状态且确有负责人的工单。 */
    public PageResult<Ticket> reassignQueue(CurrentUser user, int page, int size) {
        requireAdmin(user);
        long offset = offset(page, size);
        return new PageResult<>(requests.tickets(size, offset), requests.ticketCount(), page, size);
    }

    /** 按申请编号精确读取的办理详情；历史项只读。 */
    public Assignment approval(CurrentUser user, long id) {
        requireAdmin(user);
        Request request = requests.request(id);
        if (request == null) {
            throw missing();
        }
        Ticket ticket = find(id(request.ticketId()));
        return assignment(ticket, request,
                PENDING.equals(request.status()) && WORKING.contains(ticket.status())
                        ? candidates(ticket).stream()
                            .filter(candidate -> "TRANSFER".equals(request.type()) || candidate.canCollaborate()).toList()
                        : List.of());
    }

    /** 按原工单位置读取在办分配，供目录与通知按票跳转。 */
    public Assignment reassignable(CurrentUser user, long id) {
        requireAdmin(user);
        Ticket ticket = find(id);
        requireWorking(ticket);
        return assignment(ticket, requests.latest(id, null), candidates(ticket));
    }

    /** 只在已授权办理详情里附加双方当前工作信息。 */
    private Assignment assignment(Ticket ticket, Request request, List<Candidate> candidates) {
        long ticketId = id(ticket.id());
        return new Assignment(ticket, request, candidates,
                ticket.workerId() == null ? null : requests.snapshot(ticketId, id(ticket.workerId())),
                request == null ? null : requests.snapshot(ticketId, id(request.targetId())));
    }

    /** 当前负责人提交，待审状态与业务工单状态独立。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Request submit(CurrentUser user, long ticketId, Submit command) {
        requireWorker(user);
        if (command == null || command.type() == null || !TYPES.contains(command.type())) {
            throw invalid("请选择转派或协办");
        }
        long target = id(command.targetId());
        String reason = reason(command.reason(), "请填写申请原因");
        lockTicket(ticketId);
        Ticket ticket = own(ticketId, user.id());
        lockAccounts(user.id(), target);
        if (!completion.activeWorker(user.id())) {
            throw denied();
        }
        validate(ticket, command.version());
        if (requests.latest(ticketId, null) != null) {
            throw pending();
        }
        target(ticket, target, "TRANSFER".equals(command.type()));
        Timestamp now = dispatch.now();
        long requestId;
        try {
            requestId = requests.insert(ticketId, user.id(), target, ticket.version(), command.type(), reason, now);
        } catch (DuplicateKeyException ex) {
            throw pending();
        }
        requests.log(ticketId, user.id(), "WORKER", "TASK_REQUESTED", ticket.status(), ticket.status(),
                "COLLABORATE".equals(command.type()) ? "已申请协办" : "已申请转派", null, now);
        dispatch.audit(user.id(), "TASK_REQUESTED", "TICKET", ticketId, auditRequest(requestId));
        for (long admin : repository.admins()) {
            requests.notify(key(requestId, "created"), admin, ticketId, "TASK_REQUEST_CREATED", now);
        }
        return requests.request(requestId);
    }

    /** 管理员审批只可作用于当前同版本、同负责人的待审申请。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result decide(CurrentUser user, long requestId, Decision command) {
        requireAdmin(user);
        if (command == null || command.approved() == null) {
            throw invalid("请选择通过或驳回");
        }
        Request first = requests.request(requestId);
        if (first == null) {
            throw missing();
        }
        long ticketId = id(first.ticketId());
        lockTicket(ticketId);
        Request request = requests.request(requestId);
        Ticket ticket = find(ticketId);
        if (request == null || !PENDING.equals(request.status()) || request.ticketVersion() != ticket.version()
                || !Objects.equals(ticket.workerId(), request.requesterId())) {
            throw DispatchService.conflict();
        }
        validate(ticket, command.version());
        long owner = id(request.requesterId());
        long candidate = id(request.targetId());
        lockAccounts(user.id(), owner, candidate);
        requireAdmin(user);
        Timestamp now = dispatch.now();
        boolean approved = Boolean.TRUE.equals(command.approved());
        String reason = approved ? null : reason(command.reason(), "请填写驳回原因");
        int next = ticket.version();
        boolean transfer = "TRANSFER".equals(request.type());
        var chosen = approved ? target(ticket, candidate, transfer) : null;
        if (approved && transfer) {
            DispatchService.verifyLoad(chosen.worker(), command.confirmedLoad());
        }
        if (!requests.decide(requestId, approved ? "APPROVED" : "REJECTED", reason, user.id(), now)) {
            throw DispatchService.conflict();
        }
        if (approved) {
            if (transfer) {
                next = changeOwner(ticket, candidate, user.id(), chosen, now);
            } else {
                try {
                    if (!requests.addCollaborator(ticketId, candidate)) {
                        throw collaborationFailure(ticketId, new IllegalStateException("协办写入行数不符"));
                    }
                } catch (org.springframework.dao.DataAccessException ex) {
                    throw collaborationFailure(ticketId, ex);
                }
            }
        }
        String action = approved ? "TASK_REQUEST_APPROVED" : "TASK_REQUEST_REJECTED";
        requests.log(ticketId, user.id(), "ADMIN", action, ticket.status(), ticket.status(),
                approved ? "管理员通过调度申请" : "管理员驳回调度申请", null, now);
        dispatch.audit(user.id(), action, "TICKET", ticketId, auditRequest(requestId));
        requests.notify(key(requestId, approved ? "approved" : "rejected"), owner, ticketId, action, now);
        if (approved) {
            requests.notify(key(requestId, "approved"), candidate, ticketId, action, now);
        }
        return new Result(ticket.status(), next);
    }

    /** 管理员主动改派，在当前工单事务内废止旧申请及旧协办授权。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result reassign(CurrentUser user, long ticketId, Reassign command) {
        requireAdmin(user);
        if (command == null) {
            throw invalid("请填写改派信息");
        }
        long targetId = id(command.targetId());
        String reason = reason(command.reason(), "请填写改派原因");
        lockTicket(ticketId);
        Ticket ticket = find(ticketId);
        validate(ticket, command.version());
        long owner = id(ticket.workerId());
        lockAccounts(user.id(), owner, targetId);
        requireAdmin(user);
        var chosen = target(ticket, targetId, true);
        DispatchService.verifyLoad(chosen.worker(), command.confirmedLoad());
        Timestamp now = dispatch.now();
        int next = changeOwner(ticket, targetId, user.id(), chosen, now);
        requests.expire(ticketId, "管理员已直接改派", now);
        requests.log(ticketId, user.id(), "ADMIN", "TASK_REASSIGNED", ticket.status(), ticket.status(),
                "管理员改派维修工：" + chosen.worker().name(), reason, now);
        dispatch.audit(user.id(), "TASK_REASSIGNED", "TICKET", ticketId, "{\"workerId\":\"" + targetId + "\"}");
        String key = "task-reassign:" + ticketId + ":" + next;
        requests.notify(key, targetId, ticketId, "DISPATCH_ASSIGNED", now);
        requests.notify(key, owner, ticketId, "TASK_REASSIGNED_AWAY", now);
        return new Result(ticket.status(), next);
    }

    /** 实际负责人退回待派，重用原队列规则与通知。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result returnTask(CurrentUser user, long ticketId, ReturnTask command) {
        requireWorker(user);
        if (command == null) {
            throw invalid("请填写退回信息");
        }
        String reason = reason(command.reason(), "请填写退回原因");
        lockTicket(ticketId);
        Ticket ticket = own(ticketId, user.id());
        lockAccounts(user.id());
        if (!completion.activeWorker(user.id())) {
            throw denied();
        }
        validate(ticket, command.version());
        Timestamp now = dispatch.now();
        if (!requests.changeOwner(ticketId, user.id(), null, ticket.version(), "PENDING")) {
            throw DispatchService.conflict();
        }
        requests.revokeCollaborators(ticketId);
        requests.expire(ticketId, "负责人已退回工单", now);
        requests.returnToQueue(ticketId, now, repository.held(ticketId));
        requests.log(ticketId, user.id(), "WORKER", "TASK_RETURNED", ticket.status(), "PENDING",
                "维修工退回待分配", reason, now);
        dispatch.audit(user.id(), "TASK_RETURNED", "TICKET", ticketId, "{}");
        int next = ticket.version() + 1;
        for (long admin : repository.admins()) {
            requests.notify("task-return:" + ticketId + ":" + next, admin, ticketId, "TASK_RETURNED", now);
        }
        events.publishEvent(new DispatchDelivery.CapacityChanged());
        return new Result("PENDING", next);
    }

    /** 上传协办照片前核对关系、工单和版本，不能冒用负责人照片接口。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = IOException.class)
    public Map<String, String> upload(CurrentUser user, long ticketId, int version, MultipartFile file) throws IOException {
        collaboration(user, ticketId, version);
        return storage.uploadCollaboration(user.id(), ticketId, version, file);
    }

    /** 把协办图片作为独立处理材料绑定；任一不符则整组回滚。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result evidence(CurrentUser user, long ticketId, Evidence command) {
        requireWorker(user);
        if (command == null || command.photoIds() == null || command.photoIds().isEmpty()
                || command.photoIds().size() > 3) {
            throw invalid("请选择 1 至 3 张协办现场照片");
        }
        var ids = command.photoIds().stream().map(TaskRequestService::id).sorted().distinct().toList();
        if (ids.size() != command.photoIds().size()) {
            throw invalid("协办照片不得重复");
        }
        String note = command.note() == null ? null : reason(command.note(), "协办说明应为 1 至 500 字");
        Ticket ticket = collaboration(user, ticketId, command.version());
        Timestamp now = dispatch.now();
        long logId = requests.log(ticketId, user.id(), "WORKER", "TASK_COLLABORATION_PHOTO", ticket.status(),
                ticket.status(), "协办人上传处理照片", note, now);
        for (long photo : ids) {
            if (files.bindCollaboration(photo, user.id(), ticketId, ticket.version(), logId, now.toInstant()) != 1) {
                throw invalid("协办照片已失效，请重新选择");
            }
        }
        return new Result(ticket.status(), ticket.version());
    }

    /** 在相同锁顺序内校验协办人与当前版本。 */
    private Ticket collaboration(CurrentUser user, long ticketId, Integer version) {
        requireWorker(user);
        lockTicket(ticketId);
        Ticket ticket = find(ticketId);
        lockAccounts(user.id());
        if (!completion.activeWorker(user.id()) || !requests.collaborator(ticketId, user.id())) {
            throw missing();
        }
        validate(ticket, version);
        return ticket;
    }

    /** 与已实现的正式险情维修完成共享事件→工单锁序；不逆序锁新登记。 */
    private void lockTicket(long id) {
        var before = emergencies.activeForTicket(id, true);
        if (completion.task(id, true) == null) {
            throw missing();
        }
        var after = emergencies.activeForTicket(id, false);
        if (!Objects.equals(before == null ? null : before.id(), after == null ? null : after.id())) {
            throw DispatchService.conflict();
        }
    }

    /** 与自动派单、在岗及配置共享账号锁，并用统一顺序避免多票交叉死锁。 */
    private void lockAccounts(Long... users) {
        Stream.of(users).distinct().sorted().forEach(repository::lockAccount);
    }

    /** 重新检查人员可办理资格；审批和直接改派在账号与工单锁内进行。 */
    private DispatchCandidateScorer.Ranked target(Ticket ticket, long candidate, boolean transfer) {
        if (Objects.equals(ticket.workerId(), Long.toString(candidate))) {
            throw invalid("不能选择当前负责人");
        }
        if (!transfer && requests.collaborator(id(ticket.id()), candidate)) {
            throw invalid("该维修工已是本工单协办人");
        }
        return repository.candidates(repository.order(id(ticket.id()), false), false, true).stream()
                .filter(worker -> worker.id() == candidate).map(DispatchCandidateScorer::score).findFirst()
                .orElseThrow(() -> invalid("目标维修工不符合当前在岗、技能或账号条件"));
    }

    /** 显示合规候选，真正通过时仍要重验。 */
    private List<Candidate> candidates(Ticket ticket) {
        var collaborators = Set.copyOf(requests.collaborators(id(ticket.id())));
        return repository.candidates(repository.order(id(ticket.id()), false), false, true).stream()
                .filter(worker -> !Objects.equals(ticket.workerId(), Long.toString(worker.id())))
                .map(DispatchCandidateScorer::score).sorted(DispatchCandidateScorer.manualOrder()).map(row -> {
                    var worker = row.worker();
                    return new Candidate(Long.toString(worker.id()), worker.name(), worker.load(),
                            worker.maxLoad(), true, !collaborators.contains(worker.id()));
                }).toList();
    }

    /** 记录安全类型与原始堆栈，不保留可能含 SQL、正文或个人信息的原异常内容、原因链与抑制异常。 */
    private BizException collaborationFailure(long ticketId, RuntimeException failure) {
        log.error("协办写入失败 ticket={} traceId={}", ticketId,
                edu.campus.repair.util.TraceIdUtil.current(), sanitizedFailure(failure));
        return new BizException(BizCode.CONFLICT, "TASK_WRITE_FAILED", "协办未生效，请刷新后重试");
    }

    /** 安全异常包装只承接原始堆栈帧，避免异常链和数据库诊断文本泄漏。 */
    static RuntimeException sanitizedFailure(RuntimeException failure) {
        var safe = new IllegalStateException("协办写入失败: " + failure.getClass().getSimpleName());
        safe.setStackTrace(failure.getStackTrace());
        return safe;
    }

    /** 当前负责人变动后撤旧协办授权、补调度记录并按既有机制唤醒。 */
    private int changeOwner(Ticket ticket, long target, long admin, DispatchCandidateScorer.Ranked chosen, Timestamp now) {
        long ticketId = id(ticket.id());
        try {
            if (!requests.changeOwner(ticketId, id(ticket.workerId()), target, ticket.version(), ticket.status())) {
                throw DispatchService.conflict();
            }
            requests.revokeCollaborators(ticketId);
            requests.recordReassignment(ticketId, ticket.version() + 1, target, admin, chosen.total(),
                    "管理员调整负责人" + chosen.worker().overloadDetail(), now);
        } catch (org.springframework.dao.DataAccessException ex) {
            log.error("工单改派写入失败 ticket={} traceId={}", ticketId, edu.campus.repair.util.TraceIdUtil.current(), ex);
            throw new BizException(BizCode.CONFLICT, "TASK_WRITE_FAILED", "改派未生效，请刷新后重试");
        }
        events.publishEvent(new DispatchDelivery.CapacityChanged());
        return ticket.version() + 1;
    }

    /** 统一校验状态、负责人和展示给操作者的版本。 */
    private static void validate(Ticket ticket, Integer version) {
        if (version == null || version < 0) {
            throw invalid("请刷新工单后重试");
        }
        requireWorking(ticket);
        if (ticket.version() != version) {
            throw DispatchService.conflict();
        }
    }

    /** 新调度操作只允许在办；既有完成对 IN_PROGRESS 的兼容由原服务负责。 */
    private static void requireWorking(Ticket ticket) {
        if (ticket.workerId() == null || !WORKING.contains(ticket.status())) {
            throw DispatchService.conflict();
        }
    }

    /** 工作台不能借工单编号区分本人的记录与他人的记录。 */
    private Ticket own(long ticket, long owner) {
        Ticket row = find(ticket);
        if (!Objects.equals(row.workerId(), Long.toString(owner))) {
            throw missing();
        }
        return row;
    }

    /** 精确读取工单，不退回任何其它工单。 */
    private Ticket find(long ticket) {
        Ticket row = requests.ticket(ticket);
        if (row == null) {
            throw missing();
        }
        return row;
    }

    /** 真实维修身份不允许管理端兼任者绕过负责人限制。 */
    private static void requireWorker(CurrentUser user) {
        if (user == null || !user.hasRole("WORKER") || user.hasRole("ADMIN")) {
            throw denied();
        }
    }

    /** JWT 与当前账号、当前角色共同授权管理员办理。 */
    private void requireAdmin(CurrentUser user) {
        if (user == null || !user.hasRole("ADMIN") || !repository.hasActiveRole(user.id(), "ADMIN")) {
            throw denied();
        }
    }

    /** 字段验证与统一分页上限。 */
    private static long offset(int page, int size) {
        if (page < 1 || page > 100_000 || size < 1 || size > 50) {
            throw invalid("分页参数无效");
        }
        return (page - 1L) * size;
    }

    /** 业务日志中仅保存受控文本长度。 */
    private static String reason(String input, String message) {
        String value = input == null ? "" : input.strip();
        if (value.isEmpty() || value.length() > 500) {
            throw invalid(message);
        }
        return value;
    }

    /** 编号为正十进制并沿用平台统一解析。 */
    public static long id(String raw) {
        if (raw == null || !raw.matches("[1-9][0-9]{0,18}")) {
            throw invalid("编号无效");
        }
        return DispatchWorkerService.id(raw);
    }

    /** 确定性的申请通知业务键。 */
    private static String key(long id, String action) {
        return "task-request:" + id + ":" + action;
    }

    /** 审计只写申请编号，不复制私人描述。 */
    private static String auditRequest(long id) {
        return "{\"requestId\":\"" + id + "\"}";
    }

    /** 参数及资格错误。 */
    private static BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "TASK_INVALID", message);
    }

    /** 安全的权限错误。 */
    private static BizException denied() {
        return new BizException(BizCode.FORBIDDEN, "TASK_DENIED", "无权办理此任务");
    }

    /** 不使用存在性差异暴露不属于当前身份的任务。 */
    private static BizException missing() {
        return new BizException(BizCode.NOT_FOUND, "TASK_TARGET_MISSING", "任务或申请不存在或无法查看");
    }

    /** 保留旧待审申请，不覆盖原申请内容。 */
    private static BizException pending() {
        return new BizException(BizCode.CONFLICT, "TASK_REQUEST_PENDING", "已有申请在审批中");
    }
}

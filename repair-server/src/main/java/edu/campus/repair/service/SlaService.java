package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.SlaMapper;
import edu.campus.repair.mapper.SlaMapper.Pending;
import edu.campus.repair.mapper.SlaMapper.Policy;
import edu.campus.repair.mapper.SlaMapper.Ticket;
import edu.campus.repair.mapper.TaskRequestMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.LongStream;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 维修超时标记与改派分两个可重放事务，始终以当前授权和工单状态为准。 */
@Service
@RequiredArgsConstructor
public class SlaService {
    private static final Set<String> ACTIVE = Set.of("PENDING", "NEEDS_DISPATCH", "ASSIGNED", "PROCESSING", "IN_PROGRESS");
    private final SlaMapper mapper;
    private final ProductionEmergencyMapper emergencies;
    private final DispatchRepository dispatch;
    private final TaskRequestMapper notices;
    private final DispatchService dispatchService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 管理员可读写的调度策略；生效时点只能由服务端设定。 */
    public record PolicyView(boolean autoReassign, Instant effectiveFrom, int version) { }

    /** 设置请求由当前管理员提交，携带页面看到的版本。 */
    public record PolicyUpdate(Boolean autoReassign, Integer version) { }

    /** 不允许普通报修人和维修工读取或管理全局调度策略。 */
    @Transactional(readOnly = true)
    public PolicyView settings(CurrentUser user) {
        requireAdmin(user);
        return view(mapper.policy(false));
    }

    /** 设置变更和审计同事务，重复设置不重新开窗，旧页面不能逆转他人操作。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PolicyView updateSettings(CurrentUser user, PolicyUpdate command) {
        requireAdmin(user);
        if (command == null || command.autoReassign() == null || command.version() == null || command.version() < 0) {
            throw new BizException(BizCode.VALIDATION, "SLA_POLICY_INVALID", "请选择是否自动改派并提供当前版本");
        }
        // 与调度提交一致：先账号，再策略；并在账号锁内重新授权。
        dispatch.lockAccount(user.id());
        requireAdmin(user);
        Policy current = mapper.policy(true);
        boolean enabled = command.autoReassign();
        if (current.autoReassign() == enabled) {
            return view(current);
        }
        if (command.version() != current.version()
                || !mapper.updatePolicy(enabled, enabled ? activationTime() : null, current.version())) {
            throw new BizException(BizCode.CONFLICT, "SLA_POLICY_CHANGED", "设置已更新，请刷新后重试");
        }
        dispatchService.audit(user.id(), "SLA_POLICY_CHANGED", "SLA_POLICY", 1,
                "{\"autoReassign\":" + enabled + "}");
        return view(mapper.policy(false));
    }

    /** 按期望状态只记一次事实；异常完整回滚，任何通知都先进入现有发件箱。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void markDue(long id, Instant cutoff) {
        var ticket = mapper.lockTicket(id);
        if (ticket == null || ticket.overdue() || !ACTIVE.contains(ticket.status())
                || ticket.deadline().isAfter(cutoff)) {
            return;
        }
        var policy = mapper.policy(false);
        var skip = eligibility(ticket, policy);
        if (!mapper.mark(ticket, cutoff)) {
            throw DispatchService.conflict();
        }
        Instant observed = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        mapper.insert(ticket, observed, policy.version(), skip);
        mapper.log(ticket, "OVERDUE", "维修超过承诺时限", observed);
        var audience = new HashSet<>(dispatch.admins());
        if (ticket.owner() != null && dispatch.hasActiveRole(ticket.owner(), "WORKER")) {
            audience.add(ticket.owner());
        }
        audience.stream().sorted().forEach(user -> send("sla:overdue:" + id, user, id, "SLA_OVERDUE", observed));
    }

    /** 扫描可恢复未做完的决策；不可从本事务调用人工调度接口或改变验收/险情状态。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void decide(long id, Instant now) {
        // 和原任务变更路径同序；即使锁定时尚无事件也要复读防止并发新建。
        var before = emergencies.activeForTicket(id, true);
        var ticket = mapper.lockTicket(id);
        if (ticket == null) {
            return;
        }
        var after = emergencies.activeForTicket(id, false);
        if (!Objects.equals(before == null ? null : before.id(), after == null ? null : after.id())) {
            throw DispatchService.conflict();
        }
        var pending = mapper.pending(id);
        if (pending == null) {
            return;
        }
        String skip = decisionSkip(ticket, pending);
        if (skip != null) {
            finish(id, "SKIPPED", skip, null, now);
            return;
        }
        var order = dispatch.order(id, false);
        var winner = rank(order, ticket.owner());
        if (winner == null) {
            // 发件箱外键会共享锁住收件人账号，须在锁定策略之前写入，但此时尚未提交。
            for (long admin : dispatch.admins().stream().sorted().toList()) {
                send("sla:noCandidate:" + id, admin, id, "SLA_NO_CANDIDATE", now);
            }
            if (!samePolicy(pending, ticket, mapper.policy(true))) {
                // 回滚所有暂写的通知；下次扫描终止旧策略决策，不错误通知管理员。
                throw DispatchService.conflict();
            }
            finish(id, "NO_CANDIDATE", "NO_ELIGIBLE_WORKER", null, now);
            return;
        }

        // 两张工单竞争一个人时用原账号锁复核容量；不在持锁时增补较小 ID。
        long nextOwner = winner.worker().id();
        LongStream.of(ticket.owner(), nextOwner).sorted().forEach(dispatch::lockAccount);
        var stillEligible = dispatch.candidates(order, true, true).stream()
                .filter(worker -> worker.id() == nextOwner).map(DispatchCandidateScorer::score).findFirst().orElse(null);
        if (!samePolicy(pending, ticket, mapper.policy(true))) {
            finish(id, "SKIPPED", "POLICY_CHANGED", null, now);
            return;
        }
        if (stillEligible == null) {
            throw DispatchService.conflict();
        }
        if (!mapper.reassign(ticket, nextOwner)) {
            throw DispatchService.conflict();
        }
        mapper.recordDispatch(ticket, nextOwner, stillEligible.total(), now);
        mapper.log(ticket, "REASSIGNED", "维修超时，系统已调整负责人", now);
        finish(id, "REASSIGNED", null, nextOwner, now);
        String key = "sla:reassign:" + id + ":" + (ticket.version() + 1);
        send(key, nextOwner, id, "DISPATCH_ASSIGNED", now);
        send(key, ticket.owner(), id, "TASK_REASSIGNED_AWAY", now);
        events.publishEvent(new DispatchDelivery.CapacityChanged());
    }

    /** 现在没有当前合规人选才作出不改派决策；轮次、期限、险情和待审批变化直接终止。 */
    private String decisionSkip(Ticket ticket, Pending pending) {
        if (!ticket.overdue() || !Objects.equals(ticket.owner(), pending.owner())
                || ticket.version() != pending.version() || !ticket.status().equals(pending.status())) {
            return "TICKET_CHANGED";
        }
        if (!samePolicy(pending, ticket, mapper.policy(false))) {
            return "POLICY_CHANGED";
        }
        if (mapper.coordinated(ticket.id())) {
            return "COORDINATION_ACTIVE";
        }
        Instant assignedAt = mapper.assignedAt(ticket);
        if (assignedAt == null) {
            return "ASSIGNMENT_UNKNOWN";
        }
        return assignedAt.isBefore(ticket.deadline()) ? null : "ASSIGNED_AFTER_DEADLINE";
    }

    /** 有效期开始前到期、处理中、未分配或策略关闭时，只记录提醒。 */
    private static String eligibility(Ticket ticket, Policy policy) {
        if (!"ASSIGNED".equals(ticket.status()) || ticket.owner() == null) {
            return "STATE_NOT_REASSIGNABLE";
        }
        if (!policy.autoReassign() || policy.effectiveFrom() == null) {
            return "POLICY_DISABLED";
        }
        return ticket.deadline().isBefore(policy.effectiveFrom()) ? "BEFORE_POLICY_EFFECTIVE" : null;
    }

    /** 开关当前仍启用且属于相同启用轮次才能继续。 */
    private static boolean samePolicy(Pending pending, Ticket ticket, Policy policy) {
        return policy.version() == pending.policyVersion() && eligibility(ticket, policy) == null;
    }

    /** 楼栋只作偏好，始终排除当前负责人并使用既有候选和稳定打分。 */
    private DispatchCandidateScorer.Ranked rank(DispatchRepository.Order order, long currentOwner) {
        return dispatch.candidates(order, true, true).stream().filter(worker -> worker.id() != currentOwner)
                .map(DispatchCandidateScorer::score).min(DispatchCandidateScorer.order()).orElse(null);
    }

    /** 业务决策写入是必需副作用，未写入时整票回滚。 */
    private void finish(long id, String decision, String reason, Long target, Instant now) {
        if (!mapper.finish(id, decision, reason, target, now)) {
            throw DispatchService.conflict();
        }
    }

    /** 延用可靠通知发件箱；不在工单事务内调用网络。 */
    private void send(String key, long user, long ticket, String type, Instant now) {
        notices.notify(key, user, ticket, type, Timestamp.from(now));
    }

    /** 版本冲突比对前后都校验真实在用角色，不相信请求体传来的身份。 */
    private void requireAdmin(CurrentUser user) {
        if (user == null || !user.hasRole("ADMIN") || !dispatch.hasActiveRole(user.id(), "ADMIN")) {
            throw new BizException(BizCode.FORBIDDEN, "SLA_POLICY_FORBIDDEN", "只有启用的管理员可以管理超时策略");
        }
    }

    /** 毫秒字段不向前舍入生效时点，防止刚到期旧单被纳入新窗口。 */
    private Instant activationTime() {
        Instant now = clock.instant();
        Instant floor = now.truncatedTo(ChronoUnit.MILLIS);
        return now.equals(floor) ? floor : floor.plusMillis(1);
    }

    /** 持久层物理标识不返回到接口。 */
    private static PolicyView view(Policy policy) {
        return new PolicyView(policy.autoReassign(), policy.effectiveFrom(), policy.version());
    }
}

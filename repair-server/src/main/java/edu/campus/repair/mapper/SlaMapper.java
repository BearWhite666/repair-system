package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.TicketQueryModels.SlaEscalation;
import edu.campus.repair.util.TraceIdUtil;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 按单据持久化一次维修超时及决策，不变更险情或验收状态。 */
@Repository
@RequiredArgsConstructor
public class SlaMapper {
    private static final String ACTIVE = "'PENDING','NEEDS_DISPATCH','ASSIGNED','PROCESSING','IN_PROGRESS'";
    private final JdbcTemplate db;

    /** 到期扫描稳定游标。 */
    public record Due(long id, Instant deadline) { }

    /** 工单锁保护的当前状态。 */
    public record Ticket(long id, Instant deadline, String status, Long owner, int version, boolean overdue) { }

    /** 启用时点与策略版本，避免先关闭后再开启时沿用上一轮超时决策。 */
    public record Policy(boolean autoReassign, Instant effectiveFrom, int version) { }

    /** 决策前需匹配仍然有效的派单快照。 */
    public record Pending(String status, Long owner, int version, int policyVersion) { }

    /** 只挑仍需升级的工单；按到期时间、ID 顺序分页，锁工单在单独事务进行。 */
    public List<Due> due(Instant cutoff, Due after, int limit) {
        String sql = "SELECT id,sla_deadline FROM ticket WHERE overdue=FALSE AND status IN (" + ACTIVE
                + ") AND sla_deadline<=?";
        String order = " ORDER BY sla_deadline,id LIMIT ?";
        var end = Timestamp.from(cutoff);
        if (after == null) {
            return db.query(sql + order, (row, n) -> new Due(row.getLong(1), row.getTimestamp(2).toInstant()),
                    end, limit);
        }
        var last = Timestamp.from(after.deadline());
        return db.query(sql + " AND (sla_deadline>? OR (sla_deadline=? AND id>?))" + order,
                (row, n) -> new Due(row.getLong(1), row.getTimestamp(2).toInstant()), end, last, last, after.id(), limit);
    }

    /** 读取未完成的自动改派决策；扫描不持有台账锁地等待工单。 */
    public List<Long> decisions(long after, int limit) {
        return db.queryForList("""
                SELECT ticket_id FROM ticket_sla_escalation
                WHERE decision='PENDING' AND ticket_id>? ORDER BY ticket_id LIMIT ?
                """, Long.class, after, limit);
    }

    /** 取得与原任务流转共享的工单行锁。 */
    public Ticket lockTicket(long id) {
        return db.query("""
                SELECT id,sla_deadline,status,assignee_id,version,overdue FROM ticket WHERE id=? FOR UPDATE
                """, (row, n) -> new Ticket(row.getLong(1), row.getTimestamp(2).toInstant(), row.getString(3),
                row.getObject(4, Long.class), row.getInt(5), row.getBoolean(6)), id).stream().findFirst().orElse(null);
    }

    /** 查询管理员录入的持久策略；写设置和最终改派使用同一锁。 */
    public Policy policy(boolean lock) {
        return db.queryForObject("SELECT auto_reassign,effective_from,version FROM ticket_sla_policy WHERE id=1"
                + (lock ? " FOR UPDATE" : ""), (row, n) -> new Policy(row.getBoolean(1),
                        instant(row.getTimestamp(2)), row.getInt(3)));
    }

    /** 已锁定设置行时按版本更新；当前事务读取后返回实际状态。 */
    public boolean updatePolicy(boolean enabled, Instant effective, int version) {
        return db.update("""
                UPDATE ticket_sla_policy SET auto_reassign=?,effective_from=?,version=version+1
                WHERE id=1 AND version=?
                """, enabled, timestamp(effective), version) == 1;
    }

    /** 截止当刻计为超时；只有一次条件写可成功，标记不占用业务流转版本。 */
    public boolean mark(Ticket ticket, Instant now) {
        return db.update("""
                UPDATE ticket SET overdue=TRUE
                WHERE id=? AND status=? AND version=? AND overdue=FALSE AND sla_deadline<=?
                """, ticket.id(), ticket.status(), ticket.version(), Timestamp.from(now)) == 1;
    }

    /** 标记、台账与站内通知由上层在同一个事务提交。 */
    public void insert(Ticket ticket, Instant now, int policyVersion, String skip) {
        db.update("""
                INSERT INTO ticket_sla_escalation(ticket_id,deadline,detected_at,observed_status,observed_owner_id,
                    observed_version,policy_version,decision,reason_code,decided_at)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, ticket.id(), Timestamp.from(ticket.deadline()), Timestamp.from(now), ticket.status(), ticket.owner(),
                ticket.version(), policyVersion, skip == null ? "PENDING" : "SKIPPED", skip,
                skip == null ? null : Timestamp.from(now));
    }

    /** 工单锁内读取唯一待决快照。 */
    public Pending pending(long id) {
        return db.query("""
                SELECT observed_status,observed_owner_id,observed_version,policy_version
                FROM ticket_sla_escalation WHERE ticket_id=? AND decision='PENDING'
                """, (row, n) -> new Pending(row.getString(1), row.getObject(2, Long.class), row.getInt(3),
                row.getInt(4)), id).stream().findFirst().orElse(null);
    }

    /** 只有已存在且尚待处置的台账可进入终决，失败由事务全量回滚。 */
    public boolean finish(long id, String decision, String reason, Long target, Instant now) {
        return db.update("""
                UPDATE ticket_sla_escalation SET decision=?,reason_code=?,target_id=?,decided_at=?
                WHERE ticket_id=? AND decision='PENDING'
                """, decision, reason, target, Timestamp.from(now), id) == 1;
    }

    /** 只在已授权的管理员查询投影中读取此结果。 */
    public SlaEscalation summary(long id) {
        return db.query("""
                SELECT detected_at,decision,reason_code,decided_at FROM ticket_sla_escalation WHERE ticket_id=?
                """, (row, n) -> new SlaEscalation(instant(row.getTimestamp(1)), row.getString(2), row.getString(3),
                instant(row.getTimestamp(4))), id).stream().findFirst().orElse(null);
    }

    /** 不将当前处于险情冻结、审批或协作中的工单自动移交。 */
    public boolean coordinated(long id) {
        return Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM emergency_case WHERE active_ticket=?)
                    OR EXISTS(SELECT 1 FROM dispatch_job WHERE ticket_id=? AND state='HOLD')
                    OR EXISTS(SELECT 1 FROM task_request WHERE pending_ticket_id=?)
                    OR EXISTS(SELECT 1 FROM ticket_collaborator WHERE ticket_id=?)
                """, Boolean.class, id, id, id, id));
    }

    /** 检查最近一轮实际派给当前负责人的时间；无记录时不猜测。 */
    public Instant assignedAt(Ticket ticket) {
        return db.query("""
                SELECT created_at FROM dispatch_record WHERE ticket_id=? AND ticket_version=? AND worker_id=?
                """, (row, n) -> row.getTimestamp(1).toInstant(), ticket.id(), ticket.version(), ticket.owner())
                .stream().findFirst().orElse(null);
    }

    /** 保持已派状态，只替换当前负责人并提升工单版本。 */
    public boolean reassign(Ticket ticket, long target) {
        return db.update("""
                UPDATE ticket SET assignee_id=?,version=version+1
                WHERE id=? AND assignee_id=? AND version=? AND status='ASSIGNED' AND overdue=TRUE
                """, target, ticket.id(), ticket.owner(), ticket.version()) == 1;
    }

    /** 与既有派单记录兼容，标记系统执行和超时来源。 */
    public void recordDispatch(Ticket ticket, long target, BigDecimal score, Instant now) {
        db.update("""
                INSERT INTO dispatch_record(ticket_id,ticket_version,worker_id,mode,actor_id,rule_version,
                    score,reason,created_at,trace_id)
                VALUES (?,?,?,'AUTO',NULL,'sla-v1',?,'维修超时自动改派',?,?)
                """, ticket.id(), ticket.version() + 1, target, score, Timestamp.from(now), TraceIdUtil.current());
    }

    /** 系统时间线不冒用任何账号，只记事实与可见的通用原因。 */
    public void log(Ticket ticket, String action, String remark, Instant now) {
        db.update("""
                INSERT INTO ticket_log(ticket_id,actor_id,actor_role,action,from_status,to_status,remark,created_at)
                VALUES (?,NULL,'SYSTEM',?,?,?,?,?)
                """, ticket.id(), action, ticket.status(), ticket.status(), remark, Timestamp.from(now));
    }

    /** 可空时间戳存为可空瞬时值。 */
    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    /** 可空瞬时值存为可空时间戳。 */
    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
}

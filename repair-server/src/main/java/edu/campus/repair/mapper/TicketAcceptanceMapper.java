package edu.campus.repair.mapper;

import edu.campus.repair.util.TraceIdUtil;
import java.sql.Timestamp;
import java.sql.Statement;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 工单验收状态、审计和原维修工返工通知的持久层。 */
@Repository
@RequiredArgsConstructor
public class TicketAcceptanceMapper {
    private final JdbcTemplate db;

    /** 锁内读取本轮验收所需的最小工单信息。 */
    public record Ticket(long id, long reporter, Long worker, String status, int version,
            Timestamp dueAt) { }

    /** 取得与维修完成及派单共用的工单行锁。 */
    public Ticket lock(long id) {
        return db.query("""
                SELECT id,reporter_id,assignee_id,status,version,confirmation_due_at FROM ticket WHERE id=? FOR UPDATE
                """, (row, n) -> new Ticket(row.getLong(1), row.getLong(2), row.getObject(3, Long.class),
                row.getString(4), row.getInt(5), row.getTimestamp(6)), id).stream().findFirst().orElse(null);
    }

    /** 批量筛选到期的待确认工单；险情独立跟踪。 */
    public List<Long> due(Timestamp now, int limit) {
        return db.queryForList("""
                SELECT id FROM ticket
                WHERE status='PENDING_CONFIRM' AND confirmation_due_at<=?
                ORDER BY confirmation_due_at,id LIMIT ?
                """, Long.class, now, limit);
    }

    /** 确认时复查工单版本和状态，不修改关联险情。 */
    public boolean confirm(Ticket ticket, Timestamp now, boolean automatic) {
        return db.update("""
                UPDATE ticket SET status='COMPLETED', completed_at=?, confirmation_method=?, version=version+1
                WHERE id=? AND version=? AND status='PENDING_CONFIRM'
                """, now, automatic ? "AUTO" : "MANUAL", ticket.id(), ticket.version()) == 1;
    }

    /** 恢复原维修工的活跃任务并释放本轮验收时间。 */
    public boolean rework(Ticket ticket) {
        return db.update("""
                UPDATE ticket SET status='PROCESSING', repair_completed_at=NULL, confirmation_due_at=NULL,
                    completed_at=NULL, confirmation_method=NULL, version=version+1
                WHERE id=? AND version=? AND status='PENDING_CONFIRM' AND assignee_id IS NOT NULL
                """, ticket.id(), ticket.version()) == 1;
    }

    /** 同一事务记录公开时间线和内部审计；自动操作使用系统身份。 */
    public long log(long ticket, Long actor, String action, String status, Timestamp now, String remark) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO ticket_log(ticket_id,actor_id,actor_role,action,from_status,to_status,created_at,remark)
                    VALUES (?,?,?,?,'PENDING_CONFIRM',?,?,?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, ticket);
            statement.setObject(2, actor);
            statement.setString(3, actor == null ? "SYSTEM" : "REPORTER");
            statement.setString(4, action);
            statement.setString(5, status);
            statement.setTimestamp(6, now);
            statement.setString(7, remark);
            return statement;
        }, key);
        db.update("""
                INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,after_data,trace_id,created_at)
                VALUES (?,?,'TICKET',?,'SUCCESS',?,?,?)
                """, actor == null ? 0L : actor, action, ticket, "{\"status\":\"" + status + "\"}",
                TraceIdUtil.current(), now);
        return key.getKey().longValue();
    }

    /** 为本轮被退回的工单向原维修工写入唯一站内通知。 */
    public void notifyWorker(Ticket ticket, Timestamp now) {
        notice(ticket, ticket.worker(), "rework", "TICKET_REWORK_REQUESTED", now);
    }

    /** 人工验收通知原维修工；自动验收另通知原报修人，不改工单生命周期。 */
    public void notifyConfirmation(Ticket ticket, Timestamp now, boolean automatic) {
        String type = automatic ? "TICKET_AUTO_CONFIRMED" : "TICKET_CONFIRMED";
        String prefix = automatic ? "auto-confirm" : "confirm";
        if (ticket.worker() != null) {
            notice(ticket, ticket.worker(), prefix, type, now);
        }
        if (automatic && !java.util.Objects.equals(ticket.worker(), ticket.reporter())) {
            notice(ticket, ticket.reporter(), prefix, type, now);
        }
    }

    /** 同工单、同版本、同动作写一次；由本轮业务状态条件防重。 */
    private void notice(Ticket ticket, long receiver, String prefix, String type, Timestamp now) {
        db.update("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,available_at,created_at)
                VALUES (?,?,?,?,'READY',?,?)
                """, prefix + ":" + ticket.id() + ":" + (ticket.version() + 1), receiver, ticket.id(), type, now, now);
    }
}

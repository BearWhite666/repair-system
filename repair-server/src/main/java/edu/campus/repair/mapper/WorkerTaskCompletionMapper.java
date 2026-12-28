package edu.campus.repair.mapper;

import java.sql.Timestamp;
import java.sql.Statement;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 维修工完成任务与开启本轮报修人验收的持久层。 */
@Repository
@RequiredArgsConstructor
public class WorkerTaskCompletionMapper {
    private final JdbcTemplate db;

    /** 工单的当前负责人、报告人、状态及并发版本。 */
    public record Task(long id, Long assignee, long reporter, String status, int version) { }

    /** 读取真实工作单，必要时取得与派单共享的工单锁。 */
    public Task task(long id, boolean lock) {
        return db.query("SELECT id,assignee_id,reporter_id,status,version FROM ticket WHERE id=?"
                + (lock ? " FOR UPDATE" : ""), (row, n) -> new Task(row.getLong(1),
                row.getObject(2, Long.class), row.getLong(3), row.getString(4), row.getInt(5)), id)
                .stream().findFirst().orElse(null);
    }

    /** 权限在锁内重新检查；不要求当前在岗、技能或可用接单容量。 */
    public boolean activeWorker(long user) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM user_account a WHERE a.id=? AND a.status='ACTIVE'
                AND EXISTS(SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                    WHERE ur.user_id=a.id AND r.code='WORKER')
                AND NOT EXISTS(SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                    WHERE ur.user_id=a.id AND r.code='ADMIN')
                """,
                Integer.class, user) == 1;
    }

    /** 完成当前被派维修任务，进入待报修人确认；不填最终结单时间。 */
    public boolean complete(Task task, long actor, Timestamp now, Timestamp deadline) {
        return db.update("""
                UPDATE ticket SET status='PENDING_CONFIRM',version=version+1,
                    repair_completed_at=?,confirmation_due_at=?,completed_at=NULL,confirmation_method=NULL
                WHERE id=? AND assignee_id=? AND version=? AND status IN ('ASSIGNED','PROCESSING','IN_PROGRESS')
                """,now,deadline,task.id(),actor,task.version()) == 1;
    }

    /** 每轮完成日志是照片的唯一持久关联；说明不覆盖原业务描述。 */
    public long log(Task task, long worker, Timestamp now, String remark, String note) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO ticket_log(ticket_id,actor_id,actor_role,action,from_status,to_status,created_at,remark,repair_note)
                    VALUES (?,?,'WORKER','REPAIR_COMPLETED',?,'PENDING_CONFIRM',?,?,?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, task.id());
            statement.setLong(2, worker);
            statement.setString(3, task.status());
            statement.setTimestamp(4, now);
            statement.setString(5, remark);
            statement.setString(6, note);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    /** 当前待确认轮的原始完成证据。 */
    public record CompletionLog(long id, long actor, String note) { }

    /** 最后真实完成日志按ID取，不能跳过最新一轮以匹配旧证据。 */
    public CompletionLog latestCompletion(long ticket) {
        return db.query("""
                SELECT id,actor_id,repair_note FROM ticket_log WHERE ticket_id=? AND action='REPAIR_COMPLETED'
                ORDER BY id DESC LIMIT 1
                """, (row,n) -> new CompletionLog(row.getLong(1),row.getLong(2),row.getString(3)), ticket)
                .stream().findFirst().orElse(null);
    }

    /** 报修人收到待确认的持久站内通知；重试不重复发送。 */
    public void receipt(Task task, Timestamp now) {
        db.update("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,available_at,created_at)
                VALUES (?,?,?,'REPAIR_COMPLETED','READY',?,?)
                ""","repair:" + task.id() + ":" + (task.version() + 1),task.reporter(),task.id(),now,now);
    }
}

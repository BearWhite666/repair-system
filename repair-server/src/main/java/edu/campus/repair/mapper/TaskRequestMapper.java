package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.TaskRequestModels.Request;
import edu.campus.repair.common.dto.TaskRequestModels.Ticket;
import edu.campus.repair.common.dto.TaskRequestModels.WorkerSnapshot;
import edu.campus.repair.util.TraceIdUtil;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** 任务申请及处理操作的数据访问，写入由调用方共用同一工单事务。 */
@Repository
@RequiredArgsConstructor
public class TaskRequestMapper {
    private static final String TICKET = """
            SELECT t.id,t.ticket_no,t.title,t.building,t.room,c.name,t.status,t.version,t.assignee_id,p.display_name
            FROM ticket t JOIN category c ON c.id=t.category_id LEFT JOIN user_profile p ON p.user_id=t.assignee_id
            """;
    private static final String WORKING = " t.assignee_id IS NOT NULL AND t.status IN ('ASSIGNED','PROCESSING') ";
    private static final String REQUEST = """
            SELECT q.id,q.ticket_id,t.ticket_no,t.title,q.requester_id,p.display_name,q.target_id,w.display_name,
              q.ticket_version,q.request_type,q.status,q.reason,q.decision_reason,q.created_at
            FROM task_request q JOIN ticket t ON t.id=q.ticket_id
            LEFT JOIN user_profile p ON p.user_id=q.requester_id
            LEFT JOIN user_profile w ON w.user_id=q.target_id
            """;
    private final JdbcTemplate db;

    /** 取当前业务工单状态和负责人。 */
    public Ticket ticket(long id) {
        return db.query(TICKET + " WHERE t.id=?", TaskRequestMapper::ticketRow, id).stream().findFirst().orElse(null);
    }

    /** 管理员在办改派目录。 */
    public List<Ticket> tickets(int size, long offset) {
        return db.query(TICKET + " WHERE " + WORKING + " ORDER BY t.created_at DESC,t.id DESC LIMIT ? OFFSET ?",
                TaskRequestMapper::ticketRow, size, offset);
    }

    /** 以实际配置显示双方比较信息；仅用于当前已授权办理页。 */
    public WorkerSnapshot snapshot(long ticket, long account) {
        return db.query("""
                SELECT p.display_name,COALESCE(w.on_duty,FALSE),
                    EXISTS (SELECT 1 FROM dispatch_worker_skill s JOIN category c ON c.id=s.category_id
                        WHERE s.worker_id=a.id AND s.category_id=t.category_id AND c.status='ENABLED'),
                    (SELECT COUNT(*) FROM ticket z WHERE z.assignee_id=a.id AND z.status IN ('ASSIGNED','PROCESSING','IN_PROGRESS')),
                    COALESCE(w.max_load,0)
                FROM ticket t JOIN user_account a ON a.id=?
                LEFT JOIN user_profile p ON p.user_id=a.id LEFT JOIN dispatch_worker_profile w ON w.worker_id=a.id
                WHERE t.id=?
                """, (row, index) -> new WorkerSnapshot(row.getString(1), row.getBoolean(2), row.getBoolean(3),
                        row.getLong(4), row.getInt(5)), account, ticket).stream().findFirst().orElse(null);
    }

    /** 改派目录总数与投影共用在办谓词。 */
    public long ticketCount() {
        return db.queryForObject("SELECT COUNT(*) FROM ticket t WHERE " + WORKING, Long.class);
    }

    /** 将数据库行转换成前端只读摘要。 */
    private static Ticket ticketRow(ResultSet row, int index) throws SQLException {
        return new Ticket(row.getString(1), row.getString(2), row.getString(3), row.getString(4), row.getString(5),
                row.getString(6), row.getString(7), row.getInt(8), row.getString(9), row.getString(10));
    }

    /** 读取本人最新申请或当前待审，条件与角色由服务层限定。 */
    public Request latest(long ticket, Long requester) {
        return (requester == null
                ? db.query(REQUEST + " WHERE q.pending_ticket_id=?", TaskRequestMapper::requestRow, ticket)
                : db.query(REQUEST + " WHERE q.ticket_id=? AND q.requester_id=? ORDER BY q.id DESC LIMIT 1",
                        TaskRequestMapper::requestRow, ticket, requester)).stream().findFirst().orElse(null);
    }

    /** 精确按申请主键读取状态，供管理员审批及失效判定。 */
    public Request request(long id) {
        return db.query(REQUEST + " WHERE q.id=?", TaskRequestMapper::requestRow, id).stream().findFirst().orElse(null);
    }

    /** 调度审批只读队列，历史不会被误选为待审。 */
    public List<Request> requests(String type, int size, long offset) {
        return db.query(REQUEST + " WHERE q.status='PENDING_APPROVAL' AND (? IS NULL OR q.request_type=?)"
                        + " ORDER BY q.created_at,q.id LIMIT ? OFFSET ?", TaskRequestMapper::requestRow,
                type, type, size, offset);
    }

    /** 与审批队列同谓词计算总数。 */
    public long requestCount(String type) {
        return db.queryForObject("SELECT COUNT(*) FROM task_request WHERE status='PENDING_APPROVAL'"
                + " AND (? IS NULL OR request_type=?)", Long.class, type, type);
    }

    /** 只在本人当前工单范围内读取此通知对应的明确驳回原因。 */
    public String rejection(long id, long ticket, long requester) {
        return db.query("""
                SELECT decision_reason FROM task_request WHERE id=? AND ticket_id=? AND requester_id=?
                    AND status='REJECTED' AND decided_by IS NOT NULL
                """, (row, index) -> row.getString(1), id, ticket, requester).stream().findFirst().orElse(null);
    }

    /** 将申请投影转换成按字符串传输编号的 DTO。 */
    private static Request requestRow(ResultSet row, int index) throws SQLException {
        return new Request(row.getString(1), row.getString(2), row.getString(3), row.getString(4),
                row.getString(5), row.getString(6), row.getString(7), row.getString(8), row.getInt(9),
                row.getString(10), row.getString(11), row.getString(12), row.getString(13), row.getTimestamp(14).toInstant());
    }

    /** 工单锁内创建申请；唯一索引仍防止产生第二条待审。 */
    public long insert(long ticket, long owner, long target, int version, String type, String reason, Timestamp time) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO task_request(ticket_id,requester_id,target_id,ticket_version,request_type,status,
                        reason,created_at) VALUES (?,?,?,?,?,'PENDING_APPROVAL',?,?)
                    """, new String[] {"id"});
            statement.setLong(1, ticket);
            statement.setLong(2, owner);
            statement.setLong(3, target);
            statement.setInt(4, version);
            statement.setString(5, type);
            statement.setString(6, reason);
            statement.setTimestamp(7, time);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    /** 人工审核只变更真正仍待审的这一申请。 */
    public boolean decide(long id, String status, String reason, long admin, Timestamp time) {
        return db.update("""
                UPDATE task_request SET status=?,decision_reason=?,decided_by=?,decided_at=?
                WHERE id=? AND status='PENDING_APPROVAL'
                """, status, reason, admin, time, id) == 1;
    }

    /** 结束旧审批而不冒充人工决策；调用前必须持有工单锁。 */
    public boolean expire(long ticket, String reason, Timestamp time) {
        return db.update("""
                UPDATE task_request SET status='REJECTED',decision_reason=?,decided_by=NULL,decided_at=?
                WHERE pending_ticket_id=?
                """, reason, time, ticket) == 1;
    }

    /** 改派保持工单状态；退回清除负责人，不更改原创建时间。 */
    public boolean changeOwner(long ticket, long previous, Long next, int version, String state) {
        return db.update("""
                UPDATE ticket SET assignee_id=?,status=?,version=version+1
                WHERE id=? AND assignee_id=? AND version=? AND status IN ('ASSIGNED','PROCESSING')
                """, next, state, ticket, previous, version) == 1;
    }

    /** 只检查当前生效的协办关系。 */
    public boolean collaborator(long ticket, long user) {
        return db.queryForObject("SELECT COUNT(*) FROM ticket_collaborator WHERE ticket_id=? AND worker_id=?",
                Integer.class, ticket, user) == 1;
    }

    /** 读取当前协办关系集合，一次查询用于候选资格比较。 */
    public List<Long> collaborators(long ticket) {
        return db.queryForList("SELECT worker_id FROM ticket_collaborator WHERE ticket_id=?", Long.class, ticket);
    }

    /** SQL 联合主键阻止重复追加。 */
    public boolean addCollaborator(long ticket, long user) {
        return db.update("INSERT INTO ticket_collaborator(ticket_id,worker_id) VALUES (?,?)", ticket, user) == 1;
    }

    /** 改派或退回结束旧授权，有据可查的历史仍保留。 */
    public void revokeCollaborators(long ticket) {
        db.update("DELETE FROM ticket_collaborator WHERE ticket_id=?", ticket);
    }

    /** 重新调度时保持原创建顺序、险情优先级和有效冻结。 */
    public void returnToQueue(long ticket, Timestamp now, boolean held) {
        db.update("""
                INSERT INTO dispatch_job(ticket_id,state,available_at) VALUES (?,?,?)
                ON DUPLICATE KEY UPDATE state=VALUES(state),available_at=VALUES(available_at),attempts=0,reason=NULL
                """, ticket, held ? "HOLD" : "READY", now);
    }

    /** 改派写入现有派单记录，暂不改变老客户端支持的 MANUAL 枚举。 */
    public void recordReassignment(long id, int version, long target, long admin, java.math.BigDecimal score,
            String reason, Timestamp now) {
        db.update("""
                INSERT INTO dispatch_record(ticket_id,ticket_version,worker_id,mode,actor_id,rule_version,
                    score,reason,created_at,trace_id)
                VALUES (?,?,?,'MANUAL',?,'v1',?,?,?,?)
                """, id, version, target, admin, score, reason, now, TraceIdUtil.current());
    }

    /** 处理日志与业务状态同事务；仅专用协办日志携带照片关联编号。 */
    public long log(long ticket, long actor, String role, String action, String from, String to,
            String remark, String note, Timestamp time) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO ticket_log(ticket_id,actor_id,actor_role,action,from_status,to_status,remark,repair_note,created_at)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, ticket);
            statement.setLong(2, actor);
            statement.setString(3, role);
            statement.setString(4, action);
            statement.setString(5, from);
            statement.setString(6, to);
            statement.setString(7, remark);
            statement.setString(8, note);
            statement.setTimestamp(9, time);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    /** 复用发件箱的事件／收件人唯一约束，提交前不发送网络消息。 */
    public void notify(String key, long receiver, long ticket, String type, Timestamp time) {
        db.update("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,available_at,created_at)
                VALUES (?,?,?,?,'READY',?,?)
                """, key, receiver, ticket, type, time, time);
    }
}

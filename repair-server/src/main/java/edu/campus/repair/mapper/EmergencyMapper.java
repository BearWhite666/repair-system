package edu.campus.repair.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Database access for durable intake, timer work, and simulated delivery. */
@Repository
@RequiredArgsConstructor
public class EmergencyMapper {
    private final JdbcTemplate db;

    /** State read under the incident lock for every mutation. */
    public record Incident(long id, long ticket, String phase, String summary, long primaryId, long backup,
                           long supervisor, long owner, Long claimant, int level, Timestamp deadline, int version) { }

    /** Serialize admission and rolling quota per account. */
    public void lockReporter(long uid) {
        db.queryForObject("SELECT id FROM user_account WHERE id=? FOR UPDATE", Long.class, uid);
    }

    /** Require active authorized recipients and an administrator for final escalation. */
    public boolean roster(long primary, long backup, long supervisor) {
        return db.queryForObject("""
                SELECT COUNT(DISTINCT a.id) FROM user_account a
                JOIN user_role ur ON ur.user_id=a.id JOIN `role` r ON r.id=ur.role_id
                LEFT JOIN role_permission rp ON rp.role_id=r.id
                LEFT JOIN permission p ON p.id=rp.permission_id
                WHERE a.status='ACTIVE' AND a.id IN (?,?,?)
                AND (r.code='ADMIN' OR (a.id<>? AND p.code='emergency:handle'))
                """, Integer.class, primary, backup, supervisor, supervisor) == 3;
    }

    /** Retrieve a replay even after the incident was closed. */
    public Map<String, Object> replay(long uid, String key) {
        return db.queryForList("""
                SELECT r.case_id,r.fingerprint,c.ticket_id FROM emergency_report r
                JOIN emergency_case c ON c.id=r.case_id WHERE c.workflow_mode='SIMULATION' AND r.reporter=? AND r.request_key=?
                """, uid, key).stream().findFirst().orElse(null);
    }

    /** Only explicitly correlated unresolved incidents can merge. */
    public Incident active(long uid, String key, Long ticket) {
        var ids = db.queryForList("""
                SELECT id FROM emergency_case WHERE workflow_mode='SIMULATION' AND reporter=? AND (active_key=? OR active_ticket=?) FOR UPDATE
                """, Long.class, uid, key, ticket);
        if (ids.size() > 1) {
            throw new edu.campus.repair.common.error.BizException(
                    edu.campus.repair.common.response.BizCode.CONFLICT, "EVENT_CONFLICT", "事件编号与工单不一致");
        }
        return ids.isEmpty() ? null : get(ids.get(0), true);
    }

    /** Count accepted new incidents, excluding retries and supplements. */
    public int recent(long uid, Timestamp since) {
        return db.queryForObject("SELECT COUNT(*) FROM emergency_case WHERE workflow_mode='SIMULATION' AND reporter=? AND created_at>?",
                Integer.class, uid, since);
    }

    /** Validate ownership and serialize with both dispatch paths. */
    public boolean eligible(long uid, long ticket) {
        return !db.queryForList("""
                SELECT id FROM ticket WHERE id=? AND reporter_id=?
                AND status IN ('PENDING','ASSIGNED','PROCESSING','IN_PROGRESS') FOR UPDATE
                """, ticket, uid).isEmpty();
    }

    /** Persist pending work before any simulator can observe it. */
    public Incident create(long uid, long ticket, String key, long primary, long backup, long supervisor,
                           Timestamp now, Timestamp deadline) {
        db.update("""
                INSERT INTO emergency_case(ticket_id,reporter,active_key,active_ticket,phase,summary,
                  primary_id,backup_id,supervisor,owner_id,created_at,deadline)
                VALUES (?,?,?,?,'ROUTING','',?,?,?,?,?,?)
                """, ticket, uid, key, ticket, primary, backup, supervisor, primary, now, deadline);
        return active(uid, key, ticket);
    }

    /** Preserve every distinct report for human review. */
    public void append(long uid, String key, long id, String hash, String text, Timestamp now) {
        db.update("""
                INSERT INTO emergency_report(reporter,request_key,case_id,fingerprint,description,created_at)
                VALUES (?,?,?,?,?,?)
                """, uid, key, id, hash, text, now);
    }

    /** Never create jobs for old orders or touch an assigned ticket. */
    public boolean queue(long ticket, String state, int priority, Timestamp now) {
        if (db.queryForList("""
                SELECT id FROM ticket WHERE id=? AND status='PENDING' AND assignee_id IS NULL FOR UPDATE
                """, ticket).isEmpty()) {
            return false;
        }
        return db.update("""
                UPDATE dispatch_job SET state=?,hazard_priority=?,available_at=?,attempts=0,reason=NULL
                WHERE ticket_id=?
                """, state, priority, now, ticket) == 1;
    }

    /** Retrieve the incident; write operations must request a row lock. */
    public Incident get(long id, boolean lock) {
        return db.query("SELECT * FROM emergency_case WHERE workflow_mode='SIMULATION' AND id=?" + (lock ? " FOR UPDATE" : ""),
                (r, i) -> new Incident(id, r.getLong("ticket_id"), r.getString("phase"), r.getString("summary"),
                        r.getLong("primary_id"), r.getLong("backup_id"), r.getLong("supervisor"),
                        r.getLong("owner_id"), r.getObject("claimed_by", Long.class), r.getInt("escalation"),
                        r.getTimestamp("deadline"), r.getInt("version")), id).stream().findFirst().orElse(null);
    }

    /** Release active uniqueness only after an explicit resolution. */
    public void change(Incident c, String phase, String summary, long owner, Long claim, int level, Timestamp due) {
        boolean closed = "NORMAL".equals(phase) || "RESOLVED".equals(phase);
        db.update("""
                UPDATE emergency_case SET phase=?,summary=?,owner_id=?,claimed_by=?,escalation=?,deadline=?,
                version=version+1,active_key=CASE WHEN ? THEN NULL ELSE active_key END,
                active_ticket=CASE WHEN ? THEN NULL ELSE active_ticket END WHERE workflow_mode='SIMULATION' AND id=?
                """, phase, summary, owner, claim, level, due, closed, closed, c.id());
    }

    /** Store transitions without copying report descriptions. */
    public void log(long id, int version, Long actor, String before, String after, String action,
                    String reason, Timestamp now) {
        db.update("INSERT INTO emergency_log(case_id,version,actor,previous_phase,phase,action,reason,created_at)"
                + " VALUES(?,?,?,?,?,?,?,?)", id, version, actor, before, after, action, reason, now);
    }

    /** A local inbox row is not an acknowledgement. */
    public void notifyDuty(long id, int version, long recipient, String kind, Timestamp now) {
        db.update("INSERT INTO emergency_sim_inbox(case_id,version,recipient,kind,created_at) VALUES(?,?,?,?,?)",
                id, version, recipient, kind, now);
    }

    /** Reload unprocessed work after restart. */
    public List<Long> pending(Timestamp now) {
        return db.queryForList("""
                SELECT id FROM emergency_case WHERE workflow_mode='SIMULATION' AND (phase='ROUTING' OR (deadline<=? AND escalation<2))
                ORDER BY deadline,id LIMIT 100
                """, Long.class, now);
    }

    /** Human review reads the original and all subsequent descriptions. */
    public List<String> descriptions(long id) {
        return db.queryForList("SELECT description FROM emergency_report WHERE case_id=? ORDER BY created_at,request_key",
                String.class, id);
    }

    /** Present the actual assignment state and location without contact information. */
    public Map<String, Object> ticket(long id) {
        return db.queryForMap("""
                SELECT t.ticket_no AS "ticketNo",t.building,t.room,c.name AS category,t.status,
                       j.state AS "jobState",j.hazard_priority AS priority,t.created_at AS "createdAt"
                FROM ticket t JOIN category c ON c.id=t.category_id
                LEFT JOIN dispatch_job j ON j.ticket_id=t.id WHERE t.id=?
                """, id);
    }

    /** Audit history is read-only and cannot acknowledge an incident. */
    public List<Map<String, Object>> history(long id) {
        return db.queryForList("""
                SELECT l.version,l.action,l.reason,l.actor,l.created_at AS "at",i.recipient
                FROM emergency_log l LEFT JOIN emergency_sim_inbox i ON l.case_id=i.case_id AND l.version=i.version
                WHERE l.case_id=? ORDER BY l.version DESC
                """, id);
    }

    /** Read the simulated dispatch order without locking or modifying tickets. */
    public Map<String, Object> capacity(Timestamp now) {
        return db.queryForMap("""
                SELECT (SELECT ticket_no FROM ticket WHERE status IN ('ASSIGNED','IN_PROGRESS','PROCESSING')
                ORDER BY created_at,id LIMIT 1) AS "occupied",
                (SELECT t.ticket_no FROM dispatch_job j JOIN ticket t ON j.ticket_id=t.id
                WHERE j.state IN ('READY','WAITING') AND t.status='PENDING' AND t.assignee_id IS NULL
                AND j.available_at<=? ORDER BY j.hazard_priority DESC,t.created_at,t.id LIMIT 1) AS "nextTicket"
                """, now);
    }

    /** Read the most recent simulated notifications without changing claim state. */
    public List<Map<String, Object>> inbox() {
        return db.queryForList("""
                SELECT case_id AS "caseId",recipient,kind,created_at AS "at"
                FROM emergency_sim_inbox ORDER BY created_at DESC,case_id DESC,version DESC LIMIT 30
                """);
    }

    /** Supply category without disclosing identity. */
    public long category(long ticket) {
        return db.queryForObject("SELECT category_id FROM ticket WHERE id=?", Long.class, ticket);
    }

    /** Resolve the label to a human-readable fault category for the classifier. */
    public String categoryName(long category) {
        return db.queryForObject("SELECT name FROM category WHERE id=?", String.class, category);
    }

    /** Restrict the duty list to live incidents. */
    public List<Long> list(int offset) {
        return db.queryForList("""
                SELECT id FROM emergency_case WHERE workflow_mode='SIMULATION' AND active_ticket IS NOT NULL ORDER BY deadline,id LIMIT 50 OFFSET ?
                """, Long.class, offset);
    }
}

package edu.campus.repair.service;

import edu.campus.repair.service.DispatchCandidateScorer.Input;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL projections and shared eligibility predicates for the dispatch workflow. */
@Repository
@RequiredArgsConstructor
public class DispatchRepository {
    private static final String LOAD = """
            (SELECT COUNT(*) FROM ticket q WHERE q.assignee_id=w.worker_id
              AND q.status IN ('ASSIGNED','PROCESSING','IN_PROGRESS'))
            """;
    private static final String ROLE = """
            EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                    WHERE ur.user_id=a.id AND r.code=:role)
            """;
    private final JdbcClient jdbc;

    /** Minimal state needed by dispatch, not the reporter's private fields. */
    record Order(long id, int version, String status, long category, String building) { }

    /** Called with the ticket locked to reject inconsistent assigned rows. */
    boolean unassigned(long id) {
        return jdbc.sql("SELECT COUNT(*) FROM ticket WHERE id=:id AND assignee_id IS NULL")
                .param("id", id).query(Integer.class).single() == 1;
    }

    /** Manual dispatch must honor the same review hold as the scanner. */
    boolean held(long id) {
        return jdbc.sql("SELECT COUNT(*) FROM dispatch_job WHERE ticket_id=:id AND state='HOLD'")
                .param("id", id).query(Integer.class).single() != 0
                || jdbc.sql("SELECT COUNT(*) FROM emergency_case WHERE active_ticket=:id AND phase IN ('ROUTING','REVIEW')")
                        .param("id", id).query(Integer.class).single() != 0;
    }

    Order order(long id, boolean lock) {
        return jdbc.sql("SELECT id,version,status,category_id,building_code FROM ticket WHERE id=:id"
                        + (lock ? " FOR UPDATE" : ""))
                .param("id", id).query((rs, row) -> new Order(rs.getLong(1), rs.getInt(2),
                        rs.getString(3), rs.getLong(4), rs.getString(5))).optional().orElse(null);
    }

    /** 当前待派轮次由最近一次生命周期流转决定，只排除刚退回的原负责人。 */
    Long returnedBy(long ticket) {
        return jdbc.sql("""
                SELECT actor_id FROM (
                  SELECT actor_id,action FROM ticket_log WHERE ticket_id=:id AND action IN
                    ('TASK_RETURNED','DISPATCH','TASK_REASSIGNED','TICKET_REWORK_REQUESTED','REPAIR_COMPLETED')
                  ORDER BY id DESC LIMIT 1
                ) recent WHERE action='TASK_RETURNED' AND actor_id IS NOT NULL
                """).param("id", ticket).query(Long.class).optional().orElse(null);
    }

    /** 原自动与首次人工分配按原容量规则，不改变已有行为。 */
    List<Input> candidates(Order order) {
        return candidates(order, true, false);
    }

    /** 新申请可单独校验协办资格；协办不占负责人接单额度。 */
    List<Input> candidates(Order order, boolean capacity, boolean pureWorker) {
        return jdbc.sql("""
                SELECT w.worker_id, p.display_name, w.max_load, w.historical_rating,
                    EXISTS (SELECT 1 FROM dispatch_worker_building b
                            WHERE b.worker_id=w.worker_id AND b.building_code=:building) AS building_match,
                    (SELECT MAX(d.created_at) FROM dispatch_record d WHERE d.worker_id=w.worker_id) AS last_dispatch,
                """ + LOAD + """
                    AS active_load
                FROM dispatch_worker_profile w JOIN user_account a ON a.id=w.worker_id
                JOIN user_profile p ON p.user_id=a.id
                JOIN dispatch_worker_skill s ON s.worker_id=w.worker_id AND s.category_id=:category
                JOIN category c ON c.id=s.category_id AND c.status='ENABLED'
                WHERE a.status='ACTIVE' AND w.on_duty=TRUE AND
                """ + ROLE + (capacity ? " AND " + LOAD + " < w.max_load" : "")
                    + (pureWorker ? " AND NOT EXISTS (SELECT 1 FROM user_role ar JOIN `role` rr "
                        + "ON rr.id=ar.role_id WHERE ar.user_id=a.id AND rr.code='ADMIN')" : ""))
                .param("building", order.building()).param("category", order.category()).param("role", "WORKER")
                .query((rs, row) -> new Input(rs.getLong("worker_id"), rs.getString("display_name"),
                        rs.getBoolean("building_match"), rs.getInt("active_load"), rs.getInt("max_load"),
                        rs.getBigDecimal("historical_rating"), instant(rs.getTimestamp("last_dispatch")))).list();
    }

    String lockAccount(long id) {
        return jdbc.sql("SELECT status FROM user_account WHERE id=:id FOR UPDATE")
                .param("id", id).query(String.class).optional().orElse(null);
    }

    boolean hasRole(long id, String role) {
        return jdbc.sql("SELECT COUNT(*) FROM user_account a WHERE a.id=:id AND " + ROLE)
                .param("id", id).param("role", role).query(Integer.class).single() == 1;
    }

    /** 当前启用和持久角色对写入决策同时生效。 */
    boolean hasActiveRole(long id, String role) {
        return jdbc.sql("SELECT COUNT(*) FROM user_account a WHERE a.id=:id AND a.status='ACTIVE' AND " + ROLE)
                .param("id", id).param("role", role).query(Integer.class).single() == 1;
    }

    List<Long> admins() {
        return jdbc.sql("SELECT a.id FROM user_account a WHERE a.status='ACTIVE' AND " + ROLE)
                .param("role", "ADMIN").query(Long.class).list();
    }

    /** 读取待调度列表，不改变队列或工单状态。 */
    List<Map<String, Object>> queue(String reason, Long category, int offset, int size) {
        return queueQuery(false, reason, category, null).param("size", size).param("offset", offset)
                .query(DispatchRepository::queueRow).list();
    }

    /** 用和当前队列一致的过滤条件查一个深链接目标，不扫描分页或猜首行。 */
    java.util.Optional<Map<String, Object>> queueOne(long ticket) {
        return queueQuery(false, null, null, ticket).param("size", 1).param("offset", 0)
                .query(DispatchRepository::queueRow).optional();
    }

    /** 与数据行使用同一个授权队列谓词。 */
    int queueCount(String reason, Long category) {
        return queueQuery(true, reason, category, null).query(Integer.class).single();
    }

    /** 参数化的公共队列投影，精确 ID 条件在分页前生效。 */
    private JdbcClient.StatementSpec queueQuery(boolean count, String reason, Long category, Long ticket) {
        String query = (count ? "SELECT COUNT(*) " : """
                SELECT t.id,t.ticket_no,t.title,t.building,c.name AS category,t.priority,t.version,
                    COALESCE(j.reason,'WAITING') AS reason
                """) + """
                FROM ticket t JOIN category c ON c.id=t.category_id
                LEFT JOIN dispatch_job j ON j.ticket_id=t.id
                WHERE t.status='PENDING' AND t.assignee_id IS NULL AND COALESCE(j.state,'') <> 'HOLD'
                AND NOT EXISTS (SELECT 1 FROM emergency_case e WHERE e.active_ticket=t.id AND e.phase IN ('ROUTING','REVIEW'))
                """ + (reason == null ? "" : " AND COALESCE(j.reason,'WAITING')=:reason ")
                + (category == null ? "" : " AND t.category_id=:category ")
                + (ticket == null ? "" : " AND t.id=:ticket ")
                + (count ? "" : """
                ORDER BY COALESCE(j.hazard_priority,0) DESC,t.created_at,t.id LIMIT :size OFFSET :offset
                """);
        var spec = jdbc.sql(query);
        if (reason != null) {
            spec.param("reason", reason);
        }
        if (category != null) {
            spec.param("category", category);
        }
        if (ticket != null) {
            spec.param("ticket", ticket);
        }
        return spec;
    }

    /** 兼容既有待调度行接口，包括空标题回退。 */
    private static Map<String, Object> queueRow(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return Map.of("id", rs.getString(1), "ticketNo", rs.getString(2), "title", title(rs.getString(3)),
                "building", rs.getString(4), "category", rs.getString(5), "priority", rs.getString(6),
                "version", rs.getInt(7), "reason", rs.getString(8));
    }

    long workerCount() {
        return jdbc.sql("SELECT COUNT(*) FROM user_account a JOIN user_profile p ON p.user_id=a.id WHERE " + ROLE)
                .param("role", "WORKER").query(Long.class).single();
    }

    List<Map<String, Object>> workers(int offset, int size) {
        return jdbc.sql("""
                SELECT a.id,p.display_name,a.status,COALESCE(w.on_duty,FALSE),
                    COALESCE(w.max_load,5),COALESCE(w.version,-1)
                FROM user_account a JOIN user_profile p ON p.user_id=a.id
                LEFT JOIN dispatch_worker_profile w ON w.worker_id=a.id
                WHERE
                """ + ROLE + " ORDER BY a.id LIMIT :size OFFSET :offset")
                .param("role", "WORKER").param("size", size).param("offset", offset).query((rs, row) -> Map.<String, Object>of(
                        "id", rs.getString(1), "name", rs.getString(2), "active", "ACTIVE".equals(rs.getString(3)),
                        "onDuty", rs.getBoolean(4), "maxLoad", rs.getInt(5), "version", rs.getInt(6))).list();
    }

    private static String title(String title) {
        return title == null || title.isBlank() ? "未命名工单" : title;
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}

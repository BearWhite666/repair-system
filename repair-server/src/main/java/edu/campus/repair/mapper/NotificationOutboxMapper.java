package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.NotificationDeliveryModels.Envelope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 持久通知落箱生命周期访问；以状态、持有人与本次申领令牌约束更新。 */
@Repository
@RequiredArgsConstructor
public class NotificationOutboxMapper {
    private static final String SOURCE = """
            SELECT event_key,receiver_user_id,ticket_id,event_type,emergency_case_id,schema_version,
                   state,attempts,available_at,created_at,lease_until,failure_code
            FROM dispatch_event
            """;
    private static final String KEY = " event_key=:key AND receiver_user_id=:who ";
    private final JdbcClient jdbc;

    /** 只包含投递所需字段；不读取工单描述或用户资料。 */
    public record Event(Envelope envelope, String state, int attempts, Timestamp due, Timestamp created,
            Timestamp leaseUntil, String failureCode) { }

    /** 取可投递的记录或过期申领，随后每条使用 guarded 更新。 */
    public List<Event> due(Timestamp now, int maximum, boolean includeExpired) {
        return jdbc.sql(SOURCE + " WHERE ((state='READY' AND available_at<=:now)"
                        + (includeExpired ? " OR (state='CLAIMED' AND lease_until<=:now)" : "")
                        + ") ORDER BY available_at,event_key,receiver_user_id LIMIT :max")
                .param("now", now).param("max", maximum).query(NotificationOutboxMapper::event).list();
    }

    /** 用业务键锁定原始落箱记录；消费端据此验证投递消息。 */
    public Optional<Event> locked(Envelope envelope) {
        return keyed(SOURCE + " WHERE " + KEY + " FOR UPDATE", envelope).query(NotificationOutboxMapper::event)
                .optional();
    }

    /** CAS 允许待发或过期申领，但不覆盖已交付、发布确认或取消。 */
    public int claim(Event event, String owner, String token, Timestamp now, Timestamp until, int maximumAttempts) {
        return keyed("""
                UPDATE dispatch_event SET state='CLAIMED',attempts=attempts+1,lease_owner=:owner,
                    lease_token=:token,lease_until=:until,failure_code=NULL
                WHERE
                """ + KEY + """
                  AND attempts=:attempts AND attempts<:maximum
                  AND ((state='READY' AND available_at<=:now) OR (state='CLAIMED' AND lease_until<=:now))
                """, event.envelope()).param("owner", owner).param("token", token).param("until", until)
                .param("attempts", event.attempts()).param("maximum", maximumAttempts).param("now", now).update();
    }

    /** 崩溃且租约过期的最后一次尝试不会无限重试。 */
    public void exhaust(Event event, Timestamp now) {
        keyed("""
                UPDATE dispatch_event SET state='FAILED',failure_code='LEASE_RETRY_EXHAUSTED',
                    lease_token=NULL,lease_owner=NULL,lease_until=NULL WHERE
                """ + KEY + """
                    AND attempts=:attempts
                    AND ((state='CLAIMED' AND lease_until<=:now) OR (state='READY' AND available_at<=:now))
                """, event.envelope()).param("attempts", event.attempts()).param("now", now).update();
    }

    /** 只接受当前申领确认；迟到确认不能把 DELIVERED 改回 PUBLISHED。 */
    public void published(Envelope envelope, String token, Timestamp now) {
        keyed("""
                UPDATE dispatch_event SET state='PUBLISHED',published_at=:now,
                    lease_owner=NULL,lease_token=NULL,lease_until=NULL,failure_code=NULL WHERE
                """ + KEY + " AND state='CLAIMED' AND lease_token=:token", envelope)
                .param("now", now).param("token", token).update();
    }

    /** 当前申领失败：有限退避或记 terminal，迟到回执不会改写新申领。 */
    public void publishFailed(Envelope envelope, String token, String code, String next, Timestamp available) {
        keyed("""
                UPDATE dispatch_event SET state=:next,available_at=:available,failure_code=:code,
                    lease_owner=NULL,lease_token=NULL,lease_until=NULL WHERE
                """ + KEY + " AND state='CLAIMED' AND lease_token=:token", envelope)
                .param("next", next).param("available", available).param("code", code).param("token", token).update();
    }

    /** 已持 outbox 行锁；与通知持久化同一事务交付，清除临时申领。 */
    public void delivered(Envelope envelope) {
        keyed("""
                UPDATE dispatch_event SET state='DELIVERED',failure_code=NULL,lease_owner=NULL,
                    lease_token=NULL,lease_until=NULL WHERE
                """ + KEY, envelope).update();
    }

    /** 保存经确认的死信结果；不改已交付或业务已取消的历史。 */
    public void dead(Envelope envelope, String code) {
        keyed("""
                UPDATE dispatch_event SET state='FAILED',failure_code=:code,lease_owner=NULL,
                    lease_token=NULL,lease_until=NULL WHERE
                """ + KEY + " AND state NOT IN ('CANCELLED','DELIVERED')", envelope)
                .param("code", code).update();
    }

    /** 已持正确原始行锁，只重新开放某一失败事件的投递预算。 */
    public int replay(Envelope envelope, Timestamp now) {
        return keyed("""
                UPDATE dispatch_event SET state='READY',attempts=0,available_at=:now,published_at=NULL,
                    failure_code=NULL,lease_owner=NULL,lease_token=NULL,lease_until=NULL
                WHERE
                """ + KEY + " AND state='FAILED'", envelope).param("now", now).update();
    }

    /** 保留旧直写通知路径的失败次数和退避逻辑。 */
    public void directFailed(Envelope envelope, Timestamp now, Timestamp retry, Timestamp later) {
        keyed("""
                UPDATE dispatch_event SET state=CASE WHEN attempts>=9 THEN 'FAILED' ELSE 'READY' END,
                    available_at=CASE WHEN attempts=0 THEN :retry ELSE :later END,attempts=attempts+1,
                    failure_code='DIRECT_ERROR' WHERE
                """ + KEY + " AND state='READY' AND available_at<=:now", envelope).param("now", now)
                .param("retry", retry).param("later", later).update();
    }

    /** 对账取最久待发记录的到期时间，不返回原始事件。 */
    public Optional<Timestamp> oldestReady(Timestamp now) {
        return jdbc.sql("SELECT MIN(available_at) FROM dispatch_event WHERE state='READY' AND available_at<=:now")
                .param("now", now).query((row, index) -> row.getTimestamp(1)).optional();
    }

    /** 汇总可重新领取的过期租约。 */
    public long expiredLeases(Timestamp now) {
        return jdbc.sql("SELECT COUNT(*) FROM dispatch_event WHERE state='CLAIMED' AND lease_until<=:now")
                .param("now", now).query(Long.class).single();
    }

    /** 正常发布但过久未落库的事件需独立对账，不重复发送已确认消息。 */
    public long stalePublished(Timestamp cutoff) {
        return jdbc.sql("SELECT COUNT(*) FROM dispatch_event WHERE state='PUBLISHED' AND published_at<=:cutoff")
                .param("cutoff", cutoff).query(Long.class).single();
    }

    /** 标准化原始事件与 SQL 条件绑定。 */
    private JdbcClient.StatementSpec keyed(String sql, Envelope envelope) {
        return jdbc.sql(sql).param("key", envelope.eventKey()).param("who", envelope.receiverId());
    }

    /** 读取数据库事实，空关联不被伪造成事件编号 0。 */
    private static Event event(ResultSet row, int index) throws SQLException {
        var envelope = new Envelope(row.getInt(6), row.getString(1), row.getLong(2), row.getLong(3),
                row.getString(4), row.getObject(5, Long.class));
        return new Event(envelope, row.getString(7), row.getInt(8), row.getTimestamp(9), row.getTimestamp(10),
                row.getTimestamp(11), row.getString(12));
    }
}

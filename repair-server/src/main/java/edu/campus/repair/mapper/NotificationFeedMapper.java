package edu.campus.repair.mapper;

import edu.campus.repair.util.TraceIdUtil;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 按收件人存取通知、版本和变化；所有修改由服务单事务锁住收件人版本。 */
@Repository
@RequiredArgsConstructor
public class NotificationFeedMapper {
    private static final String EMERGENCY_ONLY = " AND n.emergency_case_id IS NOT NULL ";
    private static final String VISIBLE = " AND (deleted_seq IS NULL OR deleted_seq<created_seq) ";
    private static final String ROW = """
            SELECT n.id,n.event_key,n.event_type,n.created_at,n.read_at,n.ticket_id,
                n.emergency_case_id,n.created_seq,t.ticket_no,t.title,t.assignee_id,t.reporter_id,
                EXISTS (SELECT 1 FROM ticket_collaborator tc
                    WHERE tc.ticket_id=t.id AND tc.worker_id=n.receiver_user_id)
            FROM notification n JOIN ticket t ON t.id=n.ticket_id
            """;
    private final JdbcClient jdbc;

    /** 内部投影，权限收敛后再向浏览器输出。 */
    public record Row(long id, String eventKey, String type, Instant createdAt, Instant readAt,
            long ticketId, Long caseId, long seq, String ticketNo, String title, Long assignee, long reporter, boolean collaborator) { }

    /** 内部查出的简洁变更记录，消息正文不进入变化表。 */
    public record Diff(long rev, String kind, Long noticeId, Long throughSeq, Long hiddenCreatedSeq) { }

    /** 本人行的最小隐去状态；保留已隐藏或重新出现的通知代际。 */
    public record Dismissible(long id, long seq, Long readSeq, boolean read, Long deletedSeq) {
        /** 只有隐去版本大于等于当前通知代际才不可见。 */
        public boolean hidden() {
            return deletedSeq != null && deletedSeq >= seq;
        }
    }

    /** 首次写入安全初始化，随后持有本人版本行锁直到事务提交。 */
    public long lock(long receiver) {
        jdbc.sql("""
                INSERT INTO notification_feed_state(receiver_user_id,current_rev) VALUES (:who,0)
                ON DUPLICATE KEY UPDATE current_rev=current_rev
                """)
                .param("who", receiver).update();
        return jdbc.sql("""
                SELECT current_rev FROM notification_feed_state WHERE receiver_user_id=:who FOR UPDATE
                """).param("who", receiver).query(Long.class).single();
    }

    /** 无记录时稳定地返回初始版本，不为读请求写入状态。 */
    public long revision(long receiver) {
        return jdbc.sql("SELECT current_rev FROM notification_feed_state WHERE receiver_user_id=:who")
                .param("who", receiver).query(Long.class).optional().orElse(0L);
    }

    /** 在已持有的本人行锁下推进版本。 */
    public void revision(long receiver, long revision) {
        jdbc.sql("UPDATE notification_feed_state SET current_rev=:rev WHERE receiver_user_id=:who")
                .param("rev", revision).param("who", receiver).update();
    }

    /** 只统计本人未读；险情专用计数继续不受普通通知分页限制。 */
    public int unread(long receiver, boolean emergencyOnly) {
        return jdbc.sql("SELECT COUNT(*) FROM notification n WHERE n.receiver_user_id=:who AND n.read_at IS NULL"
                        + VISIBLE + (emergencyOnly ? EMERGENCY_ONLY : ""))
                .param("who", receiver).query(Integer.class).single();
    }

    /** 保留既有未读优先、最多 50 行的通知接口语义。 */
    public List<Row> legacy(long receiver, boolean emergencyOnly) {
        return jdbc.sql(ROW + " WHERE n.receiver_user_id=:who " + VISIBLE + (emergencyOnly ? EMERGENCY_ONLY : "") + """
                 ORDER BY CASE WHEN n.read_at IS NULL THEN 0 ELSE 1 END,n.id DESC LIMIT 50
                """).param("who", receiver).query(NotificationFeedMapper::row).list();
    }

    /** 以每人提交顺序作为稳定键；不取签发水位之后的新行。 */
    public List<Row> page(long receiver, long through, Long before, int limit) {
        var query = jdbc.sql(ROW + " WHERE n.receiver_user_id=:who AND n.created_seq<=:through " + VISIBLE
                        + (before == null ? "" : " AND n.created_seq<:before ")
                        + " ORDER BY n.created_seq DESC LIMIT :max")
                .param("who", receiver).param("through", through).param("max", limit);
        if (before != null) {
            query.param("before", before);
        }
        return query.query(NotificationFeedMapper::row).list();
    }

    /** 按通知 ID 读取本人记录；他人 ID 与不存在同样返回空。 */
    public Optional<Row> notice(long receiver, long id) {
        return jdbc.sql(ROW + " WHERE n.receiver_user_id=:who AND n.id=:id " + VISIBLE)
                .param("who", receiver).param("id", id).query(NotificationFeedMapper::row).optional();
    }

    /** 用业务事件去重键读取通知；与本人排他锁配合保持只写一次。 */
    public Optional<Long> idForEvent(long receiver, String eventKey) {
        return jdbc.sql("SELECT id FROM notification WHERE receiver_user_id=:who AND event_key=:key")
                .param("who", receiver).param("key", eventKey).query(Long.class).optional();
    }

    /** 同一收件人同一险情保留一个无人接管通知，已隐去的最新代际仍可重开。 */
    public Optional<Long> latestUnclaimed(long receiver, long caseId) {
        return jdbc.sql("""
                SELECT id FROM notification
                WHERE receiver_user_id=:who AND emergency_case_id=:case AND event_type='EMERGENCY_UNCLAIMED'
                ORDER BY created_seq DESC,id DESC LIMIT 1 FOR UPDATE
                """).param("who", receiver).param("case", caseId).query(Long.class).optional();
    }

    /** 后续事件更新原通知的最新提醒时间及代际；迟到重放不刷新该行。 */
    public int refreshUnclaimed(long receiver, long id, long caseId, Timestamp eventAt, long seq) {
        return jdbc.sql("""
                UPDATE notification SET created_at=:at,created_seq=:seq,read_at=NULL,read_seq=NULL
                WHERE receiver_user_id=:who AND id=:id AND emergency_case_id=:case
                    AND event_type='EMERGENCY_UNCLAIMED' AND created_at<:at
                """).param("who", receiver).param("id", id).param("case", caseId)
                .param("at", eventAt).param("seq", seq).update();
    }

    /** 生成本人通知，但不在这里提交；Outbox 交付标记与版本更新必须同事务成功。 */
    public void insert(long receiver, long ticket, String eventKey, String type, Timestamp eventAt,
            Long caseId, long seq) {
        jdbc.sql("""
                INSERT INTO notification(receiver_user_id,ticket_id,event_key,event_type,created_at,emergency_case_id,
                    created_seq) VALUES (:who,:ticket,:key,:type,:created,:case,:seq)
                """).param("who", receiver).param("ticket", ticket).param("key", eventKey)
                .param("type", type).param("created", eventAt).param("case", caseId).param("seq", seq).update();
    }

    /** 标记本人单条，已经读过时不写新版本。 */
    public int read(long receiver, long id, Timestamp now, long rev) {
        return jdbc.sql("""
                UPDATE notification SET read_at=:now,read_seq=:rev
                WHERE receiver_user_id=:who AND id=:id AND read_at IS NULL
                """ + VISIBLE).param("who", receiver).param("id", id).param("now", now).param("rev", rev).update();
    }

    /** 仅标记签发快照覆盖的本人全部未读行，不影响其后新到行。 */
    public int readAll(long receiver, long seq, Timestamp now, long rev) {
        return jdbc.sql("""
                UPDATE notification SET read_at=:now,read_seq=:rev
                WHERE receiver_user_id=:who AND created_seq<=:seq AND read_at IS NULL
                """ + VISIBLE).param("who", receiver).param("seq", seq).param("now", now).param("rev", rev).update();
    }

    /** 合法的新险情补报可沿用同一已读提醒重开，旧快照不可清除新提醒。 */
    public int reopenSupplement(long receiver, long id, long seq) {
        return jdbc.sql("""
                UPDATE notification SET read_at=NULL,read_seq=NULL,created_seq=:seq
                WHERE receiver_user_id=:who AND id=:id AND event_type='EMERGENCY_SUPPLEMENT'
                """).param("who", receiver).param("id", id).param("seq", seq).update();
    }

    /** 批量清除中实际匹配的已读数必须限于同一签发快照，不限当前分页。 */
    public int readCount(long receiver, long through) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM notification WHERE receiver_user_id=:who AND read_at IS NOT NULL
                    AND read_seq<=:through AND created_seq<=:through
                """ + VISIBLE).param("who", receiver).param("through", through).query(Integer.class).single();
    }

    /** 读取当前通知快照，供只读事务分辨正常隐藏与增量缺口，不使用写锁。 */
    public Optional<Dismissible> dismissalOwned(long receiver, long id) {
        return queryOwned(receiver, id, false);
    }

    /** 收件人排他锁内核验实际状态，使用当前行读而不是历史快照。 */
    public Optional<Dismissible> lockedOwned(long receiver, long id) {
        return queryOwned(receiver, id, true);
    }

    /** 只查询本人最小代际信息，即便已隐藏也可核验，不返回正文。 */
    private Optional<Dismissible> queryOwned(long receiver, long id, boolean locking) {
        return jdbc.sql("""
                SELECT id,created_seq,read_seq,read_at,deleted_seq
                FROM notification WHERE receiver_user_id=:who AND id=:id
                """ + (locking ? " FOR UPDATE" : ""))
                .param("who", receiver).param("id", id).query(NotificationFeedMapper::dismissible).optional();
    }

    /** 本人版本锁内取快照中已读且当前仍可见的所有通知，排除过后读或重开的新代际。 */
    public List<Dismissible> dismissible(long receiver, long through) {
        return jdbc.sql("""
                SELECT id,created_seq,read_seq,read_at,deleted_seq FROM notification
                WHERE receiver_user_id=:who AND read_at IS NOT NULL AND read_seq<=:through AND created_seq<=:through
                """ + VISIBLE + " ORDER BY created_seq,id")
                .param("who", receiver).param("through", through).query(NotificationFeedMapper::dismissible).list();
    }

    /** 隐去只改个人可见性，绝不删除通知、事件或读态。 */
    public int hide(long receiver, Dismissible row, long rev, Timestamp now) {
        return jdbc.sql("""
                UPDATE notification SET deleted_at=:now,deleted_seq=:rev
                WHERE receiver_user_id=:who AND id=:id AND created_seq=:seq AND read_seq=:readSeq AND read_at IS NOT NULL
                """ + VISIBLE).param("who", receiver).param("id", row.id()).param("seq", row.seq())
                .param("readSeq", row.readSeq()).param("rev", rev).param("now", now).update();
    }

    /** 本人通知隐去审计只记录相关元数据，业务正文和身份凭证不进入审计。 */
    public void auditHide(long receiver, Dismissible row, long rev, Timestamp now) {
        String detail = "{\"createdSeq\":\"" + row.seq() + "\",\"readSeq\":\"" + row.readSeq()
                + "\",\"hiddenRevision\":\"" + rev + "\"}";
        jdbc.sql("""
                INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,after_data,trace_id,created_at)
                VALUES (:who,'NOTICE_HIDE','NOTIFICATION',:id,'SUCCESS',:detail,:trace,:now)
                """).param("who", receiver).param("id", row.id()).param("detail", detail)
                .param("trace", TraceIdUtil.current()).param("now", now).update();
    }

    /** 只为当前隐去操作保存其目标代际；客户端不能误清随后重开的通知。 */
    public void recordHidden(long receiver, long rev, Dismissible row, Timestamp now) {
        jdbc.sql("""
                INSERT INTO notification_change(receiver_user_id,revision,kind,notice_id,read_through_seq,
                    created_at,hidden_created_seq)
                VALUES (:who,:rev,'HIDDEN',:id,NULL,:now,:seq)
                """).param("who", receiver).param("rev", rev).param("id", row.id())
                .param("now", now).param("seq", row.seq()).update();
        }

    /** 保存轻量版本变化，不复制通知正文。 */
    public void record(long receiver, long rev, String kind, Long noticeId, Long through, Timestamp now) {
        jdbc.sql("""
                INSERT INTO notification_change(receiver_user_id,revision,kind,notice_id,read_through_seq,created_at)
                VALUES (:who,:rev,:kind,:notice,:through,:now)
                """).param("who", receiver).param("rev", rev).param("kind", kind).param("notice", noticeId)
                .param("through", through).param("now", now).update();
    }

    /** 取可保留窗口内的版本页；调用方发现断层就强制完整重建。 */
    public List<Diff> changes(long receiver, long after, int limit, Timestamp cutoff) {
        return jdbc.sql("""
                SELECT revision,kind,notice_id,read_through_seq,hidden_created_seq FROM notification_change
                WHERE receiver_user_id=:who AND revision>:after AND created_at>=:cutoff
                ORDER BY revision LIMIT :max
                """).param("who", receiver).param("after", after).param("max", limit).param("cutoff", cutoff)
                .query((rs, n) -> new Diff(rs.getLong(1), rs.getString(2), rs.getObject(3, Long.class),
                        rs.getObject(4, Long.class), rs.getObject(5, Long.class))).list();
    }

    /** 有界清理已超过增量承诺期的变化；不删除通知本身。 */
    public int prune(Timestamp cutoff) {
        return jdbc.sql("DELETE FROM notification_change WHERE created_at<:cutoff LIMIT 1000")
                .param("cutoff", cutoff).update();
    }

    /** 只映射个人隐去状态，供无副作用的幂等性检查。 */
    private static Dismissible dismissible(ResultSet rs, int index) throws SQLException {
        return new Dismissible(rs.getLong(1), rs.getLong(2), rs.getObject(3, Long.class),
                rs.getTimestamp(4) != null, rs.getObject(5, Long.class));
    }

    /** 读取有索引的轻量行，不读取原附件、描述或私密联系字段。 */
    private static Row row(ResultSet rs, int index) throws SQLException {
        Timestamp readAt = rs.getTimestamp(5);
        return new Row(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(),
                readAt == null ? null : readAt.toInstant(), rs.getLong(6), rs.getObject(7, Long.class),
                rs.getLong(8), rs.getString(9), rs.getString(10), rs.getObject(11, Long.class), rs.getLong(12),
                rs.getBoolean(13));
    }
}

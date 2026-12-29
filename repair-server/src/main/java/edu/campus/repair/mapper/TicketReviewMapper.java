package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.TicketReviewData.Followup;
import edu.campus.repair.common.dto.TicketReviewData.Review;
import edu.campus.repair.common.dto.TicketQueryModels.ReviewCompletion;
import edu.campus.repair.util.TraceIdUtil;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** 评价、真实完工快照及低分回访的持久化。 */
@Repository
@RequiredArgsConstructor
public class TicketReviewMapper {
    private static final String REVIEW_COLUMNS = "id,ticket_id,score,comment,created_at,repair_worker_id";
    private static final String FOLLOWUP_SELECT = """
            SELECT f.id,t.id AS ticket_id,t.ticket_no,t.title,r.score,r.comment,r.repair_worker_id,
                r.created_at AS review_created_at,f.created_at,f.status,f.version,f.handled_by,f.handled_at,f.result
            FROM review_followup f JOIN ticket_review r ON r.id=f.review_id JOIN ticket t ON t.id=r.ticket_id
            """;
    private final JdbcTemplate db;
    private final TicketQueryMapper queries;

    /** 评价判断所需的工单归属和状态。 */
    public record TicketState(long reporter, String status) { }

    /** 按分值统计真实评价。 */
    public record Bucket(int score, long count) { }

    /** 读取工单当前状态；写操作使用验收 Mapper 的工单锁。 */
    public TicketState ticket(long id) {
        return db.query("SELECT reporter_id,status FROM ticket WHERE id=?",
                (rs, n) -> new TicketState(rs.getLong(1), rs.getString(2)), id).stream().findFirst().orElse(null);
    }

    /** 不跳过最新一轮：其角色、流转及时间必须对应工单真实完工，重复或不可信日志不可用。 */
    public ReviewCompletion completion(long id) {
        return queries.reviewCompletion(id);
    }

    /** 读取工单唯一评价。 */
    public Review review(long ticket) {
        return db.query("SELECT " + REVIEW_COLUMNS + " FROM ticket_review WHERE ticket_id=?",
                (rs, n) -> new Review(rs.getString("id"), rs.getString("ticket_id"), rs.getInt("score"),
                        rs.getString("comment"), instant(rs, "created_at"), rs.getString("repair_worker_id")),
                ticket).stream().findFirst().orElse(null);
    }

    /** 检查重复评价，不涉及留言正文。 */
    public boolean hasReview(long ticket) {
        return !db.queryForList("SELECT id FROM ticket_review WHERE ticket_id=?", Long.class, ticket).isEmpty();
    }

    /** 写入评分与最终完工人快照，返回评价的数据库 ID。 */
    public long insertReview(long ticket, long reporter, ReviewCompletion completion, int score, String comment,
            Timestamp now) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var ps = connection.prepareStatement("""
                    INSERT INTO ticket_review(ticket_id,reporter_id,repair_worker_id,repair_log_id,score,comment,created_at)
                    VALUES (?,?,?,?,?,?,?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, ticket);
            ps.setLong(2, reporter);
            ps.setLong(3, completion.worker());
            ps.setLong(4, completion.logId());
            ps.setInt(5, score);
            ps.setString(6, comment);
            ps.setTimestamp(7, now);
            return ps;
        }, key);
        return key.getKey().longValue();
    }

    /** 低分只新增内部工作项，不写通知事件。 */
    public void openFollowup(long review, Timestamp now) {
        db.update("INSERT INTO review_followup(review_id,status,version,created_at) VALUES (?,'OPEN',0,?)", review, now);
    }

    /** 读取指定状态的管理员回访队列。 */
    public List<Followup> followups(String status, int size, long offset) {
        return db.query(FOLLOWUP_SELECT + " WHERE f.status=? ORDER BY f.created_at DESC,f.id DESC LIMIT ? OFFSET ?",
                (rs, n) -> followupRow(rs), status, size, offset);
    }

    /** 计算与回访分页同一状态的总数。 */
    public long countFollowups(String status) {
        return db.queryForObject("SELECT COUNT(*) FROM review_followup WHERE status=?", Long.class, status);
    }

    /** 只更新工作项的处理状态与记录，不锁定或修改工单。 */
    public boolean closeFollowup(long id, int version, long admin, String result, Timestamp now) {
        return db.update("""
                UPDATE review_followup SET status='CLOSED',version=version+1,handled_by=?,handled_at=?,result=?
                WHERE id=? AND version=? AND status='OPEN'
                """, admin, now, result, id, version) == 1;
    }

    /** 读取单条管理回访。 */
    public Followup followup(long id) {
        return db.query(FOLLOWUP_SELECT + " WHERE f.id=?", (rs, n) -> followupRow(rs), id)
                .stream().findFirst().orElse(null);
    }

    /** 用一条查询聚合真实评价，不读取留言。 */
    public List<Bucket> distribution() {
        return db.query("SELECT score,COUNT(*) FROM ticket_review GROUP BY score ORDER BY score",
                (rs, n) -> new Bucket(rs.getInt(1), rs.getLong(2)));
    }

    /** 新评价与回访关闭写独立的审计，不插入虚假的工单进度日志或评价正文。 */
    public void audit(long user, String action, String resource, long id, Timestamp now) {
        db.update("""
                INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,trace_id,created_at)
                VALUES (?,?,?,?,'SUCCESS',?,?)
                """, user, action, resource, id, TraceIdUtil.current(), now);
    }

    /** 映射仅管理端可见的回访信息。 */
    private static Followup followupRow(ResultSet rs) throws SQLException {
        return new Followup(rs.getString("id"), rs.getString("ticket_id"), rs.getString("ticket_no"),
                rs.getString("title"), rs.getInt("score"), rs.getString("comment"), rs.getString("repair_worker_id"),
                instant(rs, "review_created_at"), instant(rs, "created_at"), rs.getString("status"), rs.getInt("version"),
                rs.getString("handled_by"), instant(rs, "handled_at"), rs.getString("result"));
    }

    /** 按约定以 UTC 时刻序列化，保留空值。 */
    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }
}

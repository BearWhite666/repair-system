package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.AssessmentModels.Completion;
import edu.campus.repair.common.dto.AssessmentModels.Dispatch;
import edu.campus.repair.common.dto.AssessmentModels.Filter;
import edu.campus.repair.common.dto.AssessmentModels.Ratings;
import edu.campus.repair.common.dto.AssessmentModels.Worker;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** 考核事实聚合：按人员页分批，先各自归组，避免派单、日志和评价多对多乘积。 */
@Repository
public class AssessmentMapper {
    private static final String STAFF = """
            FROM user_profile p WHERE EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
            WHERE ur.user_id=p.user_id AND r.code='WORKER')
            """;
    private static final String COMPLETED = """
            c.action='REPAIR_COMPLETED' AND c.actor_role='WORKER' AND c.to_status='PENDING_CONFIRM'
            AND c.from_status IN ('ASSIGNED','PROCESSING','IN_PROGRESS')
            """;
    private final NamedParameterJdbcTemplate db;

    /** 注入只读 SQL 入口。 */
    public AssessmentMapper(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    /** 校验当前账号仍在用，且通过 ADMIN 角色持有实际授权。 */
    public boolean mayView(long actor) {
        Long count = db.queryForObject("""
                SELECT COUNT(*) FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                JOIN user_account a ON a.id=ur.user_id JOIN role_permission rp ON rp.role_id=r.id
                JOIN permission p ON p.id=rp.permission_id WHERE ur.user_id=:id AND r.code='ADMIN'
                AND a.status='ACTIVE' AND p.code='ASSESSMENT_VIEW'
                """, new MapSqlParameterSource("id", actor), Long.class);
        return count != null && count > 0;
    }

    /** 仅返回当前维修工名册；停用账号保留其历史汇总。 */
    public long count(Filter f) {
        return db.queryForObject("SELECT COUNT(*) " + staff(f), params(f), Long.class);
    }

    /** 姓名与工号搜索为字面包含；LIKE 通配符不改变筛选范围。 */
    public List<Worker> workers(Filter f, int size, long offset) {
        return db.query("SELECT p.user_id,p.display_name,p.employee_no " + staff(f)
                        + " ORDER BY p.user_id LIMIT :size OFFSET :offset",
                params(f).addValue("size", size).addValue("offset", offset),
                (rs, i) -> new Worker(rs.getLong(1), rs.getString(2), rs.getString(3)));
    }

    /** 获取被派到本人名下且有其名下真实超时快照的工单数。 */
    public List<Dispatch> dispatch(Filter f, List<Long> ids) {
        String sql = """
                SELECT z.worker_id,COUNT(*),SUM(CASE WHEN z.late=1 OR z.timely=1 THEN 1 ELSE 0 END),SUM(z.late)
                FROM (
                    SELECT d.worker_id,d.ticket_id,
                    MAX(CASE WHEN t.sla_deadline<:end AND d.created_at<=t.sla_deadline
                        AND NOT EXISTS (SELECT 1 FROM dispatch_record n WHERE n.ticket_id=d.ticket_id
                            AND n.ticket_version>d.ticket_version AND n.created_at<=t.sla_deadline)
                        AND (SELECT h.to_status FROM ticket_log h WHERE h.ticket_id=t.id AND h.created_at<=t.sla_deadline
                            ORDER BY h.created_at DESC,h.id DESC LIMIT 1) IN ('ASSIGNED','PROCESSING','IN_PROGRESS')
                        AND ((s.deadline=t.sla_deadline AND s.detected_at>=t.sla_deadline AND s.detected_at<:end)
                          OR EXISTS (SELECT 1 FROM ticket_log f WHERE f.ticket_id=t.id
                                AND f.action='REPAIR_COMPLETED' AND f.actor_role='WORKER'
                                AND f.from_status IN ('ASSIGNED','PROCESSING','IN_PROGRESS')
                                AND f.to_status='PENDING_CONFIRM' AND f.created_at>t.sla_deadline AND f.created_at<:end))
                        THEN 1 ELSE 0 END) late,
                    MAX(CASE WHEN EXISTS (SELECT 1 FROM ticket_log c WHERE c.ticket_id=t.id AND c.actor_id=d.worker_id
                        AND c.action='REPAIR_COMPLETED' AND c.actor_role='WORKER' AND c.to_status='PENDING_CONFIRM'
                        AND c.from_status IN ('ASSIGNED','PROCESSING','IN_PROGRESS')
                        AND c.created_at>=d.created_at AND c.created_at<:end AND c.created_at<=t.sla_deadline
                        AND NOT EXISTS (SELECT 1 FROM ticket_log r WHERE r.ticket_id=c.ticket_id
                            AND r.id>c.id AND r.created_at>=c.created_at AND r.created_at<=t.sla_deadline
                            AND r.created_at<:end AND r.action='TICKET_REWORK_REQUESTED'
                            AND r.actor_role='REPORTER' AND r.from_status='PENDING_CONFIRM' AND r.to_status='PROCESSING')
                        AND NOT EXISTS (SELECT 1 FROM dispatch_record n WHERE n.ticket_id=d.ticket_id
                            AND n.ticket_version>d.ticket_version AND n.created_at<=c.created_at))
                        THEN 1 ELSE 0 END) timely
                    FROM dispatch_record d JOIN ticket t ON t.id=d.ticket_id
                    LEFT JOIN ticket_sla_escalation s ON s.ticket_id=t.id
                    WHERE d.worker_id IN (:ids) AND d.created_at>=:start AND d.created_at<:end
                """ + ticket(f) + " GROUP BY d.worker_id,d.ticket_id) z GROUP BY z.worker_id";
        return db.query(sql, params(f).addValue("ids", ids),
                (rs, i) -> new Dispatch(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)));
    }

    /** 按真实完工人区分完工轮次。后续退回只算给下一次完工前的本轮。 */
    public List<Completion> completions(Filter f, List<Long> ids) {
        String sql = """
                SELECT x.actor_id,COUNT(DISTINCT x.ticket_id),COUNT(DISTINCT CASE WHEN x.reworked=1
                    THEN x.ticket_id END),COUNT(x.owned_at),
                    COALESCE(SUM(TIMESTAMPDIFF(MICROSECOND,
                    CASE WHEN x.owned_at IS NULL THEN NULL WHEN x.returned_at>x.owned_at THEN x.returned_at
                    ELSE x.owned_at END,x.created_at)),0)
                FROM (
                    SELECT c.actor_id,c.ticket_id,c.created_at,
                    (SELECT d.created_at FROM dispatch_record d WHERE d.ticket_id=c.ticket_id
                        AND d.created_at<=c.created_at AND d.worker_id=c.actor_id
                        AND NOT EXISTS (SELECT 1 FROM dispatch_record later WHERE later.ticket_id=d.ticket_id
                            AND later.ticket_version>d.ticket_version AND later.created_at<=c.created_at)
                        ORDER BY d.ticket_version DESC LIMIT 1) owned_at,
                    (SELECT MAX(pr.created_at) FROM ticket_log pr WHERE pr.ticket_id=c.ticket_id
                        AND pr.id<c.id AND pr.created_at<=c.created_at AND pr.action='TICKET_REWORK_REQUESTED'
                        AND pr.actor_role='REPORTER' AND pr.from_status='PENDING_CONFIRM'
                        AND pr.to_status='PROCESSING') returned_at,
                    CASE WHEN EXISTS (SELECT 1 FROM ticket_log r WHERE r.ticket_id=c.ticket_id AND r.id>c.id
                        AND r.created_at>=c.created_at AND r.created_at<:end AND r.action='TICKET_REWORK_REQUESTED'
                        AND r.actor_role='REPORTER' AND r.from_status='PENDING_CONFIRM' AND r.to_status='PROCESSING'
                        AND NOT EXISTS (SELECT 1 FROM ticket_log n WHERE n.ticket_id=c.ticket_id
                          AND n.id>c.id AND n.id<r.id AND n.action='REPAIR_COMPLETED' AND n.actor_role='WORKER'
                          AND n.to_status='PENDING_CONFIRM' AND n.from_status IN ('ASSIGNED','PROCESSING','IN_PROGRESS')))
                        THEN 1 ELSE 0 END reworked
                    FROM ticket_log c JOIN ticket t ON t.id=c.ticket_id WHERE c.actor_id IN (:ids)
                    AND c.created_at>=:start AND c.created_at<:end AND
                """ + COMPLETED + ticket(f) + ") x GROUP BY x.actor_id";
        return db.query(sql, params(f).addValue("ids", ids),
                (rs, i) -> new Completion(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getBigDecimal(5)));
    }

    /** 按评价日期计入，必须能与同工单、同维修工的真实完工日志交叉验证。 */
    public List<Ratings> ratings(Filter f, List<Long> ids) {
        String sql = """
                SELECT v.repair_worker_id,COUNT(*),SUM(v.score) FROM ticket_review v
                JOIN ticket t ON t.id=v.ticket_id JOIN ticket_log c ON c.id=v.repair_log_id
                    AND c.ticket_id=t.id AND c.actor_id=v.repair_worker_id AND c.created_at<=v.created_at
                WHERE v.repair_worker_id IN (:ids) AND v.created_at>=:start AND v.created_at<:end
                    AND v.score BETWEEN 1 AND 5 AND
                """ + COMPLETED + ticket(f) + " GROUP BY v.repair_worker_id";
        return db.query(sql, params(f).addValue("ids", ids),
                (rs, i) -> new Ratings(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
    }

    /** 白名单拼接固定条件，用户值全部独立绑定。 */
    private String staff(Filter f) {
        return STAFF + (f.worker() == null ? "" : " AND p.user_id=:worker")
                + (f.keyword() == null ? "" : " AND (LOCATE(:q,p.display_name)>0 OR LOCATE(:q,p.employee_no)>0)");
    }

    /** 所有事实查询使用完全相同的工单维度。 */
    private String ticket(Filter f) {
        return (f.category() == null ? "" : " AND t.category_id=:category")
                + (f.building() == null ? "" : " AND t.building_code=:building");
    }

    /** 转换左闭右开区间；查询不依赖数据库当前时钟。 */
    private MapSqlParameterSource params(Filter f) {
        return new MapSqlParameterSource().addValue("start", Timestamp.from(f.start()))
                .addValue("end", Timestamp.from(f.end())).addValue("worker", f.worker())
                .addValue("q", f.keyword()).addValue("category", f.category()).addValue("building", f.building());
    }
}

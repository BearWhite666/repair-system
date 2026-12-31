package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.DashboardModels.Filter;
import edu.campus.repair.common.dto.DashboardModels.Option;
import edu.campus.repair.common.dto.DashboardModels.Options;
import edu.campus.repair.common.dto.DashboardModels.Ticket;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** 查询唯一工单投影，不直接拼接任何用户输入。 */
@Repository
@RequiredArgsConstructor
public class DashboardMapper {
    private static final ZoneId CAMPUS = ZoneId.of("Asia/Shanghai");
    private final NamedParameterJdbcTemplate db;

    /** 除令牌外复核实时角色、账号状态及角色权限。 */
    public boolean mayView(long actorId) {
        return Boolean.TRUE.equals(db.queryForObject("""
                SELECT CASE WHEN COUNT(*) > 0 THEN TRUE ELSE FALSE END FROM user_account a
                JOIN user_role ur ON ur.user_id=a.id JOIN `role` r ON r.id=ur.role_id
                JOIN role_permission rp ON rp.role_id=r.id JOIN permission p ON p.id=rp.permission_id
                WHERE a.id=:id AND a.status='ACTIVE' AND r.code='ADMIN' AND p.code='DASHBOARD_VIEW'
                """, new MapSqlParameterSource("id", actorId), Boolean.class));
    }

    /** 下拉使用真实项目资源，不因当前登录者缺少用户管理权限而调用另一管理接口。 */
    public Options options() {
        return new Options(options("SELECT id,name FROM category ORDER BY name,id"),
                options("SELECT building_code,building_name FROM user_building_option ORDER BY building_name,building_code"),
                options("""
                        SELECT p.user_id,CONCAT(p.display_name,' · ',p.employee_no) FROM user_profile p
                        WHERE EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id WHERE ur.user_id=p.user_id AND r.code='WORKER')
                        OR EXISTS (SELECT 1 FROM ticket t WHERE t.assignee_id=p.user_id)
                        ORDER BY p.display_name,p.user_id
                        """));
    }

    /** 执行内部固定的字典投影。 */
    private List<Option> options(String sql) {
        return db.query(sql, new MapSqlParameterSource(), (r, n) -> new Option(r.getString(1), r.getString(2)));
    }

    /** 统计和导出共用同一工单集合，可选限制只用于检测导出上限。 */
    public void each(Filter f, boolean exported, Consumer<Ticket> accept) {
        List<String> where = new ArrayList<>(List.of("t.created_at>=:from", "t.created_at<:to"));
        var params = new MapSqlParameterSource("from", f.from().atStartOfDay(CAMPUS).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime())
                .addValue("to", f.to().plusDays(1).atStartOfDay(CAMPUS).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime());
        if (f.categoryId() != null) {
            where.add("t.category_id=:category");
            params.addValue("category", f.categoryId());
        }
        if (f.buildingCode() != null) {
            where.add("t.building_code=:building");
            params.addValue("building", f.buildingCode());
        }
        if (f.workerId() != null) {
            where.add("t.assignee_id=:worker");
            params.addValue("worker", f.workerId());
        }
        String sql = """
                SELECT t.ticket_no,c.name,t.building,p.display_name,t.status,t.overdue,t.created_at,t.completed_at,
                (SELECT MAX(l.created_at) FROM ticket_log l WHERE l.ticket_id=t.id AND l.action='REPAIR_COMPLETED'
                  AND l.actor_role='WORKER' AND l.actor_id IS NOT NULL AND l.to_status='PENDING_CONFIRM'
                  AND t.status='COMPLETED') AS repaired,rv.score
                FROM ticket t JOIN category c ON c.id=t.category_id LEFT JOIN user_profile p ON p.user_id=t.assignee_id
                LEFT JOIN ticket_review rv ON rv.ticket_id=t.id WHERE
                """ + String.join(" AND ", where) + (exported ? " ORDER BY t.created_at,t.id LIMIT 10001" : "");
        db.query(sql, params, (RowCallbackHandler) r -> accept.accept(new Ticket(r.getString(1), r.getString(2), r.getString(3),
                r.getString(4), r.getString(5), r.getBoolean(6), instant(r.getObject(7, LocalDateTime.class)),
                instant(r.getObject(8, LocalDateTime.class)), instant(r.getObject(9, LocalDateTime.class)), r.getObject(10, Integer.class))));
    }

    /** UTC DATETIME 不使用 JVM 默认时区。 */
    private static Instant instant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}

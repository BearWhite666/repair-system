package edu.campus.repair.mapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import edu.campus.repair.common.dto.AuditModels.Filter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 基于现有审计表的追加和只读检索。 */
@Repository
@RequiredArgsConstructor
public class AuditLogMapper {
    private static final String COLUMNS = "id,actor_user_id,actor_kind,actor_roles,action,resource_type,resource_id,"
            + "result,reason_code,before_data,after_data,trace_id,created_at,operation_key";
    private final JdbcClient jdbc;

    /** 审计行内部投影；不读取旧原始客户端地址和浏览器标头。 */
    public record Row(long id, Long actorId, String actorKind, String roles, String action, String resourceType,
                      Long resourceId, String result, String reason, String before, String after,
                      String traceId, Instant occurredAt, String operationKey) {
    }

    /** 在调用方事务内追加；重复操作由存储层唯一约束裁决。 */
    public int insert(Row row) {
        return jdbc.sql("""
                INSERT INTO audit_log(actor_user_id,actor_kind,actor_roles,action,resource_type,resource_id,result,
                    reason_code,before_data,after_data,trace_id,created_at,operation_key)
                VALUES(:actorId,:actorKind,:roles,:action,:resourceType,:resourceId,:result,:reason,:before,:after,
                    :traceId,:occurredAt,:operationKey)
                """)
                .param("actorId", row.actorId()).param("actorKind", row.actorKind()).param("roles", row.roles())
                .param("action", row.action()).param("resourceType", row.resourceType()).param("resourceId", row.resourceId())
                .param("result", row.result()).param("reason", row.reason()).param("before", row.before()).param("after", row.after())
                .param("traceId", row.traceId()).param("occurredAt", Timestamp.from(row.occurredAt()))
                .param("operationKey", row.operationKey()).update();
    }

    /** 通过当前读核对并发提交的幂等记录，不受事务旧快照影响。 */
    public Optional<Row> lockOperation(String operationKey) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM audit_log WHERE operation_key=:key FOR UPDATE")
                .param("key", operationKey).query(this::map).optional();
    }


    /** 只接受有效账号的实际 ADMIN 角色授权，不依赖管理端通用权限或既有会话快照。 */
    public boolean mayView(long actorId) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM user_account a
                JOIN user_role ur ON ur.user_id=a.id JOIN `role` r ON r.id=ur.role_id
                JOIN role_permission rp ON rp.role_id=r.id JOIN permission p ON p.id=rp.permission_id
                WHERE a.id=:actor AND a.status='ACTIVE' AND r.code='ADMIN' AND p.code='AUDIT_VIEW'
                """).param("actor", actorId).query(Long.class).single() > 0;
    }

    /** 轻量确认实际审计数据源可访问，即使暂时无任何行。 */
    public void probe() {
        jdbc.sql("SELECT id FROM audit_log LIMIT 1").query(Long.class).optional();
    }

    /** 在固定时间边界内按稳定顺序查询审计行。 */
    public List<Row> list(Filter filter, long offset, int limit) {
        return query("SELECT " + COLUMNS, filter, " ORDER BY created_at DESC,id DESC LIMIT :limit OFFSET :offset")
                .param("limit", limit).param("offset", offset).query(this::map).list();
    }

    /** 使用与列表相同过滤条件计算总量。 */
    public long count(Filter filter) {
        return query("SELECT COUNT(*)", filter, "").query(Long.class).single();
    }

    /** 仅查询本批已授权的审计行涉及的显示名，不读取资料表的其他字段。 */
    public Map<Long, String> actorDisplayNames(List<Long> actorIds) {
        if (actorIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("SELECT user_id,display_name FROM user_profile WHERE user_id IN (:actorIds)")
                .param("actorIds", actorIds)
                .query((ResultSet rows) -> {
                    Map<Long, String> names = new HashMap<>();
                    while (rows.next()) {
                        names.put(rows.getLong("user_id"), rows.getString("display_name"));
                    }
                    return names;
                });
    }

    /** 根据主键读取审计详情。 */
    public Optional<Row> byId(long id, Instant earliest) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM audit_log WHERE id=:id AND created_at>=:earliest")
                .param("id", id).param("earliest", Timestamp.from(earliest)).query(this::map).optional();
    }

    /** 由白名单列组合 SQL 模板，所有数据作为绑定变量。 */
    private JdbcClient.StatementSpec query(String select, Filter filter, String suffix) {
        List<String> predicates = new ArrayList<>();
        predicates.add("created_at>=:start AND created_at<=:end");
        if (filter.actorId() != null || filter.actorName() != null) {
            predicates.add("actor_user_id>0 AND (actor_kind IS NULL OR actor_kind='USER')");
        }
        if (filter.actorId() != null) {
            predicates.add("actor_user_id=:actor");
        }
        if (filter.actorName() != null) {
            predicates.add("""
                    EXISTS (SELECT 1 FROM user_profile profile
                        WHERE profile.user_id=audit_log.actor_user_id AND TRIM(profile.display_name)=:actorName)
                    """);
        }
        if (filter.action() != null) {
            predicates.add("action=:action");
        }
        if (filter.resourceType() != null) {
            predicates.add("resource_type=:resourceType");
        }
        if (filter.resourceId() != null) {
            predicates.add("resource_id=:resourceId");
        }
        if (filter.result() != null) {
            predicates.add("result=:result");
        }
        if (filter.traceId() != null) {
            predicates.add("trace_id=:traceId");
        }
        JdbcClient.StatementSpec spec = jdbc.sql(select + " FROM audit_log WHERE " + String.join(" AND ", predicates) + suffix)
                .param("start", Timestamp.from(filter.from())).param("end", Timestamp.from(filter.to()));
        bind(spec, "actor", filter.actorId());
        bind(spec, "actorName", filter.actorName());
        bind(spec, "action", filter.action());
        bind(spec, "resourceType", filter.resourceType());
        bind(spec, "resourceId", filter.resourceId());
        bind(spec, "result", filter.result());
        bind(spec, "traceId", filter.traceId());
        return spec;
    }

    /** 没有对应条件时不绑定参数。 */
    private void bind(JdbcClient.StatementSpec spec, String key, Object value) {
        if (value != null) {
            spec.param(key, value);
        }
    }

    /** 映射审计行，仅保留内部安全处理所需字段。 */
    private Row map(ResultSet row, int index) throws SQLException {
        return new Row(row.getLong("id"), row.getObject("actor_user_id", Long.class), row.getString("actor_kind"),
                row.getString("actor_roles"), row.getString("action"), row.getString("resource_type"),
                row.getObject("resource_id", Long.class), row.getString("result"), row.getString("reason_code"),
                row.getString("before_data"), row.getString("after_data"), row.getString("trace_id"),
                row.getTimestamp("created_at").toInstant(), row.getString("operation_key"));
    }
}

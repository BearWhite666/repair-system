package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.DiagnosticsModels.ErrorSummary;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 只持久化短码映射和最小诊断摘要。 */
@Repository
@RequiredArgsConstructor
public class DiagnosticErrorMapper {
    private final JdbcClient jdbc;

    /** 写入固定分类和可过期的短码记录。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 3)
    public int insert(String code, String traceId, String source, String kind, String route, Instant now, Instant expiry) {
        return jdbc.sql("""
                INSERT INTO diagnostic_error(code,trace_id,source_kind,error_kind,route_code,occurred_at,expires_at)
                VALUES (:code,:trace,:source,:kind,:route,:now,:expiry)
                """).param("code", code).param("trace", traceId).param("source", source).param("kind", kind)
                .param("route", route).param("now", Timestamp.from(now)).param("expiry", Timestamp.from(expiry)).update();
    }

    /** 完整匹配尚未过期的短码。 */
    public Optional<String> traceForCode(String code, Instant now) {
        return jdbc.sql("SELECT trace_id FROM diagnostic_error WHERE code=:code AND expires_at>:now")
                .param("code", code).param("now", Timestamp.from(now)).query(String.class).optional();
    }

    /** 有界读取同一追踪编号下的固定分类。 */
    public List<ErrorSummary> byTrace(String traceId, String source, Instant now) {
        return jdbc.sql("""
                SELECT error_kind,route_code,occurred_at FROM diagnostic_error
                WHERE trace_id=:trace AND source_kind=:source AND expires_at>:now
                ORDER BY occurred_at DESC,id DESC LIMIT 20
                """).param("trace", traceId).param("source", source).param("now", Timestamp.from(now))
                .query((rs, idx) -> new ErrorSummary(rs.getString("error_kind"), rs.getString("route_code"),
                        rs.getTimestamp("occurred_at").toInstant())).list();
    }

    /** 只清理临时诊断摘要的一批过期记录，不触及审计。 */
    public int prune(Instant before) {
        return jdbc.sql("DELETE FROM diagnostic_error WHERE expires_at<=:before ORDER BY expires_at,id LIMIT 500")
                .param("before", Timestamp.from(before)).update();
    }
}

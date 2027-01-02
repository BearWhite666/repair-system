package edu.campus.repair.mapper;

import edu.campus.repair.entity.KnowledgeRows.Entry;
import edu.campus.repair.entity.KnowledgeRows.IndexJob;
import edu.campus.repair.entity.KnowledgeRows.Version;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** 知识库 DATETIME(3) 统一存取 UTC；MySQL 返回 LocalDateTime，不依赖 Spring 隐式 Instant 转换。 */
final class KnowledgeRowMappers {
    private KnowledgeRowMappers() {
    }

    /** JDBC 参数显式采用 UTC 本地日期时间，避免主机默认时区影响 DATETIME。 */
    static LocalDateTime utc(Instant value) {
        return value == null ? null : LocalDateTime.ofInstant(value, ZoneOffset.UTC);
    }

    /** MySQL 与 H2 都通过 JDBC 4.2 读取 DATETIME，空值保持为空。 */
    private static Instant instant(ResultSet row, String column) throws SQLException {
        LocalDateTime value = row.getObject(column, LocalDateTime.class);
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    /** 主档指针和创建、更新时间。 */
    static Entry entry(ResultSet row, int index) throws SQLException {
        return new Entry(row.getLong("id"), row.getString("kind"), row.getString("lifecycle"),
                row.getInt("revision"), row.getInt("latest_version"), row.getObject("active_version", Integer.class),
                row.getObject("draft_version", Integer.class), row.getObject("projection_revision", Integer.class),
                row.getLong("primary_category_id"), row.getString("normalized_name"),
                row.getObject("draft_category_id", Long.class), row.getString("draft_normalized_name"),
                row.getInt("sort_order"), instant(row, "created_at"), instant(row, "updated_at"));
    }

    /** 不可变版本：草稿尚未发布的时间为 null。 */
    static Version version(ResultSet row, int index) throws SQLException {
        return new Version(row.getLong("entry_id"), row.getInt("version"), row.getString("title"),
                row.getString("normalized_title"), row.getLong("primary_category_id"), row.getInt("sort_order"),
                row.getString("source_reference"), row.getString("verification_note"), row.getString("action_template"),
                row.getString("action_risk"), row.getString("tools_used"), row.getBoolean("user_doable"),
                row.getBoolean("approved"), row.getLong("author_id"), instant(row, "created_at"),
                instant(row, "published_at"), row.getString("answer_text"));
    }

    /** 真实索引任务及可空租约时间。 */
    static IndexJob indexJob(ResultSet row, int index) throws SQLException {
        return new IndexJob(row.getLong("id"), row.getLong("entry_id"), row.getInt("target_revision"),
                row.getString("operation"), row.getString("status"), row.getInt("attempts"), row.getString("trace_id"),
                instant(row, "next_attempt_at"), row.getString("lease_token"), instant(row, "lease_until"),
                row.getString("error_code"), instant(row, "updated_at"));
    }
}

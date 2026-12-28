package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.UserAdminModels.Actor;
import edu.campus.repair.common.dto.UserAdminModels.Job;
import edu.campus.repair.common.dto.UserAdminModels.Row;
import edu.campus.repair.common.response.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Durable queue and row results for batch account import. */
@Repository
@RequiredArgsConstructor
public class UserImportRepository {
    /** Stored queue metadata; the encrypted payload is never exposed to a controller. */
    public record Work(Job job, Actor actor, String hash, byte[] payload) { }

    private static final String VIEW = """
            SELECT id,status,total,processed,success,failed,total-processed AS unprocessed,trace_id,created_at
            FROM user_import_job
            """;
    private final JdbcClient jdbc;

    /** Find an existing caller-owned retry key. */
    public Optional<Work> findKey(long actor, String key) {
        return jdbc.sql("SELECT * FROM user_import_job WHERE actor_user_id=:actor AND idempotency_key=:key")
                .param("actor", actor).param("key", key).query(this::work).optional();
    }

    /** Insert a complete validated upload into the durable queue. */
    public void enqueue(String id, Actor actor, String key, String hash, byte[] payload, int total) {
        jdbc.sql("""
                INSERT INTO user_import_job(id,actor_user_id,idempotency_key,file_hash,payload,status,total,
                trace_id,client_ip,user_agent) VALUES (:id,:actor,:key,:hash,:payload,'QUEUED',:total,:trace,:ip,:ua)
                """).param("id", id).param("actor", actor.userId()).param("key", key).param("hash", hash)
                .param("payload", payload).param("total", total).param("trace", actor.traceId())
                .param("ip", actor.ip()).param("ua", actor.userAgent()).update();
    }

    /** Find the oldest unfinished job. Row execution is separately locked. */
    public Optional<Work> next() {
        return jdbc.sql("""
                SELECT * FROM user_import_job WHERE status IN ('QUEUED','RUNNING')
                ORDER BY created_at,id LIMIT 1
                """).query(this::work).optional();
    }

    /** Lock the job state for one atomic row result. */
    public Job lock(String id) {
        return jdbc.sql(VIEW + " WHERE id=:id FOR UPDATE").param("id", id).query(this::job).single();
    }

    /** One caller-owned job. */
    public Optional<Job> find(String id, long actor) {
        return jdbc.sql(VIEW + " WHERE id=:id AND actor_user_id=:actor")
                .param("id", id).param("actor", actor).query(this::job).optional();
    }

    /** List jobs owned by the caller. */
    public PageResult<Job> list(long actor, int page, int size) {
        long count = jdbc.sql("SELECT COUNT(*) FROM user_import_job WHERE actor_user_id=:actor")
                .param("actor", actor).query(Long.class).single();
        var items = jdbc.sql(VIEW + " WHERE actor_user_id=:actor ORDER BY created_at DESC,id DESC LIMIT :s OFFSET :o")
                .param("actor", actor).param("s", size).param("o", ((long) page - 1) * size).query(this::job).list();
        return new PageResult<>(items, count, page, size);
    }

    /** Page either all row outcomes or only errors. */
    public PageResult<Row> rows(String id, boolean errors, int page, int size) {
        String where = " WHERE job_id=:id" + (errors ? " AND status='FAILED'" : "");
        long count = jdbc.sql("SELECT COUNT(*) FROM user_import_row" + where).param("id", id).query(Long.class).single();
        var items = jdbc.sql("SELECT source_line,status,error_code,employee_no FROM user_import_row"
                        + where + " ORDER BY record_index LIMIT :s OFFSET :o")
                .param("id", id).param("s", size).param("o", ((long) page - 1) * size)
                .query((rs, i) -> new Row(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4))).list();
        return new PageResult<>(items, count, page, size);
    }

    /** Save a row result and atomically advance the job. */
    public void record(Job job, int line, Long userId, String number, String error) {
        jdbc.sql("""
                INSERT INTO user_import_row(job_id,record_index,source_line,status,error_code,employee_no,user_id)
                VALUES (:id,:idx,:line,:status,:error,:number,:user)
                """).param("id", job.id()).param("idx", job.processed()).param("line", line)
                .param("status", error == null ? "SUCCESS" : "FAILED").param("error", error)
                .param("number", number).param("user", userId).update();
        boolean done = job.processed() + 1 == job.total();
        jdbc.sql("""
                UPDATE user_import_job SET processed=processed+1,success=success+:ok,failed=failed+:bad,
                status=:status,payload=CASE WHEN :done THEN NULL ELSE payload END,
                completed_at=CASE WHEN :done THEN CURRENT_TIMESTAMP ELSE NULL END WHERE id=:id
                """).param("id", job.id()).param("ok", error == null ? 1 : 0).param("bad", error == null ? 0 : 1)
                .param("done", done).param("status", done ? "COMPLETE" : "RUNNING").update();
    }

    /** Mark a system failure distinctly from row validation and purge the source file. */
    public void stop(String id) {
        jdbc.sql("""
                UPDATE user_import_job SET status='INTERRUPTED',payload=NULL, completed_at=CURRENT_TIMESTAMP
                WHERE id=:id AND status IN ('QUEUED','RUNNING')
                """).param("id", id).update();
    }

    /** Delete old result metadata, including the row projections. */
    public void expire(java.time.Instant cutoff) {
        jdbc.sql("DELETE FROM user_import_job WHERE completed_at < :cutoff")
                .param("cutoff", java.sql.Timestamp.from(cutoff)).update();
    }

    /** 统一读取导入任务投影，使用数据库已有时间，不推断任务创建时间。 */
    private Job job(java.sql.ResultSet rs, int ignored) throws java.sql.SQLException {
        int total = rs.getInt("total");
        int processed = rs.getInt("processed");
        return new Job(rs.getString("id"), rs.getString("status"), total, processed,
                rs.getInt("success"), rs.getInt("failed"), total - processed, rs.getString("trace_id"),
                rs.getTimestamp("created_at").toInstant());
    }

    /** 将持久队列行转换为内部工作数据，复用只读任务投影。 */
    private Work work(java.sql.ResultSet rs, int ignored) throws java.sql.SQLException {
        String trace = rs.getString("trace_id");
        return new Work(job(rs, ignored),
                new Actor(rs.getLong("actor_user_id"), rs.getString("client_ip"), rs.getString("user_agent"), trace),
                rs.getString("file_hash"), rs.getBytes("payload"));
    }
}

package edu.campus.repair.mapper;

import edu.campus.repair.entity.KnowledgeRows.IndexJob;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 发布事务的知识索引出箱，与通知出箱完全隔离。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeIndexMapper {
    private static final String READY = " status='PENDING' AND next_attempt_at<=:now AND (lease_until IS NULL OR lease_until<=:now) ";
    private final JdbcClient jdbc;

    /** 事务内附上唯一目标代数；不阻塞外部代理。 */
    public void enqueue(long id, int revision, String operation, String trace, Instant now) {
        jdbc.sql("""
                INSERT INTO kb_index_job(entry_id,target_revision,operation,status,trace_id,next_attempt_at,updated_at)
                VALUES(:id,:revision,:operation,'PENDING',:trace,:now,:now)
                """).param("id", id).param("revision", revision).param("operation", operation)
                .param("trace", trace).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 选择当前到期任务，然后逐条按旧状态申领。 */
    public List<IndexJob> due(Instant now, int size) {
        return jdbc.sql("SELECT * FROM kb_index_job WHERE" + READY + "ORDER BY next_attempt_at,id LIMIT :size")
                .param("now", KnowledgeRowMappers.utc(now)).param("size", size).query(KnowledgeRowMappers::indexJob).list();
    }

    /** 认领尝试号，允许租约在进程退出后恢复。 */
    public int claim(IndexJob job, String token, Instant now, Instant until, int max) {
        return jdbc.sql("""
                UPDATE kb_index_job SET attempts=attempts+1,lease_token=:token,lease_until=:until,updated_at=:now
                WHERE id=:id AND attempts=:attempts AND attempts<:max AND
                """ + READY).param("id", job.id()).param("attempts", job.attempts()).param("max", max)
                .param("token", token).param("until", KnowledgeRowMappers.utc(until)).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 崩溃且租约过期的最后一次尝试不无限重跑。 */
    public void exhaust(IndexJob job, Instant now, int max) {
        jdbc.sql("""
                UPDATE kb_index_job SET status='FAILED',lease_token=NULL,lease_until=NULL,
                    error_code='ATTEMPTS_EXHAUSTED',updated_at=:now WHERE id=:id AND attempts>=:max AND
                """ + READY).param("id", job.id()).param("max", max).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 按操作和目标代数找到出箱权威记录。 */
    public Optional<IndexJob> locked(long id, int revision) {
        return jdbc.sql("""
                SELECT * FROM kb_index_job WHERE entry_id=:id AND target_revision=:revision FOR UPDATE
                """).param("id", id).param("revision", revision).query(KnowledgeRowMappers::indexJob).optional();
    }

    /** 读取当前唯一的索引任务。 */
    public Optional<IndexJob> current(long id, int revision) {
        return jdbc.sql("SELECT * FROM kb_index_job WHERE entry_id=:id AND target_revision=:revision")
                .param("id", id).param("revision", revision).query(KnowledgeRowMappers::indexJob).optional();
    }

    /** 发布失败使用本次租约条件写回，消费已提交时不改变结果。 */
    public void retry(IndexJob job, String token, String code, String status, Instant due, Instant now) {
        jdbc.sql("""
                UPDATE kb_index_job SET status=:status,lease_token=NULL,lease_until=NULL,error_code=:code,
                    next_attempt_at=:due,updated_at=:now WHERE id=:id AND status='PENDING' AND lease_token=:token
                """).param("id", job.id()).param("token", token).param("code", code).param("status", status)
                .param("due", KnowledgeRowMappers.utc(due)).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** MySQL 投影更新与消费确认标记必须同事务。 */
    public void synced(long id, Instant now) {
        jdbc.sql("""
                UPDATE kb_index_job SET status='SYNCED',lease_token=NULL,lease_until=NULL,error_code=NULL,
                    updated_at=:now WHERE id=:id AND status='PENDING'
                """).param("id", id).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 用当前发布快照替换投影；索引不存原始来源或用户查询。 */
    public void project(long id, int revision, Integer version) {
        jdbc.sql("DELETE FROM kb_search_term WHERE entry_id=:id").param("id", id).update();
        if (version != null) {
            jdbc.sql("""
                    INSERT INTO kb_search_term(entry_id,target_revision,normalized_term)
                    SELECT entry_id,:revision,normalized_term FROM kb_version_term WHERE entry_id=:id AND version=:version
                    """).param("id", id).param("revision", revision).param("version", version).update();
        }
    }

    /** 仅已完成或失败的目标可以人工重新排队。 */
    public void rebuild(IndexJob job, String trace, Instant now) {
        jdbc.sql("""
                UPDATE kb_index_job SET status='PENDING',attempts=0,error_code=NULL,trace_id=:trace,next_attempt_at=:now,
                    lease_token=NULL,lease_until=NULL,updated_at=:now WHERE id=:id AND status<>'PENDING'
                """).param("id", job.id()).param("trace", trace).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 管理分页只展示每个条目的当前目标状态。 */
    public List<IndexJob> page(int size, long offset) {
        return jdbc.sql("""
                SELECT j.* FROM kb_index_job j JOIN kb_entry e ON e.id=j.entry_id AND e.projection_revision=j.target_revision
                ORDER BY j.updated_at DESC,j.id DESC LIMIT :size OFFSET :off
                """).param("size", size).param("off", offset).query(KnowledgeRowMappers::indexJob).list();
    }

    /** 当前目标任务分页计数。 */
    public long count() {
        return jdbc.sql("""
                SELECT COUNT(*) FROM kb_index_job j JOIN kb_entry e
                    ON e.id=j.entry_id AND e.projection_revision=j.target_revision
                """).query(Long.class).single();
    }
}

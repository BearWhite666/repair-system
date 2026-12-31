package edu.campus.repair.service;

import edu.campus.repair.entity.KnowledgeRows.Entry;
import edu.campus.repair.entity.KnowledgeRows.IndexJob;
import edu.campus.repair.mapper.KnowledgeAdminMapper;
import edu.campus.repair.mapper.KnowledgeIndexMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 持久索引出箱的短事务领取、消费幂等及失败恢复。 */
@Service
@RequiredArgsConstructor
public class KnowledgeIndexService {
    private static final int MAX_ATTEMPTS = 5;
    private final KnowledgeIndexMapper jobs;
    private final KnowledgeAdminMapper entries;
    private final Clock clock;

    /** 仅消息路由所需字段，不能携带知识正文。 */
    public record Envelope(long entryId, int revision, String operation, String traceId) {
    }

    /** 本次租约对应的后续发布回执。 */
    public record Claim(IndexJob job, String token) {
    }

    /** 小批领取持久化待办；上次租约超时即可恢复。 */
    @Transactional
    public List<Claim> claim() {
        Instant now = clock.instant();
        List<Claim> result = new ArrayList<>();
        for (IndexJob job : jobs.due(now, 4)) {
            if (job.attempts() >= MAX_ATTEMPTS) {
                jobs.exhaust(job, now, MAX_ATTEMPTS);
                continue;
            }
            String token = UUID.randomUUID().toString();
            if (jobs.claim(job, token, now, now.plusSeconds(30), MAX_ATTEMPTS) == 1) {
                result.add(new Claim(job, token));
            }
        }
        return result;
    }

    /** 消费确认而非发出确认决定 SYNCED；迟到回执不影响已完成任务。 */
    public Envelope envelope(Claim claim) {
        IndexJob j = claim.job();
        return new Envelope(j.entryId(), j.targetRevision(), j.operation(), j.traceId());
    }

    /** 代理明确发送失败时有限退避；回执未知仍由租约过期重试。 */
    @Transactional
    public void failed(Claim claim, String code) {
        int attempt = claim.job().attempts() + 1;
        Instant now = clock.instant();
        jobs.retry(claim.job(), claim.token(), code, attempt >= MAX_ATTEMPTS ? "FAILED" : "PENDING",
                now.plusSeconds(Math.min(120, 1L << attempt)), now);
    }

    /** 以条目后任务锁序检查当前真实出箱，迟到消息绝不复活停用或覆盖新版本。 */
    @Transactional
    public void consume(Envelope event) {
        if (event == null || event.entryId() <= 0 || event.revision() <= 0 || event.traceId() == null) {
            return;
        }
        Entry entry = entries.lockEntries(List.of(event.entryId())).stream().findFirst().orElse(null);
        if (entry == null) {
            return;
        }
        IndexJob job = jobs.locked(event.entryId(), event.revision()).orElse(null);
        if (job == null || !"PENDING".equals(job.status()) || !job.operation().equals(event.operation())
                || !job.traceId().equals(event.traceId())) {
            return;
        }
        if (Objects.equals(entry.projectionRevision(), event.revision())) {
            jobs.project(entry.id(), event.revision(), entry.activeVersion());
        }
        jobs.synced(job.id(), clock.instant());
    }
}

package edu.campus.repair.mapper;

import edu.campus.repair.entity.KnowledgeRows.StatRow;
import edu.campus.repair.util.KnowledgeFeedbackToken.Scope;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 反馈幂等和汇总；不保存账号或检索原文。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeFeedbackMapper {
    private final JdbcClient jdbc;

    /** 可比较的已入库事件，防同一 eventKey 被挪给不同内容。 */
    public record Prior(String contextKey, String eventType, Long faqId, Integer faqVersion, Long categoryId,
            String topicCode) {
    }

    /** 在短事务中锁定发起人以串行化去重和频控，不把该 ID 带进统计。 */
    public boolean lockActiveActor(long id) {
        return jdbc.sql("SELECT id FROM user_account WHERE id=:id AND status='ACTIVE' FOR UPDATE")
                .param("id", id).query(Long.class).optional().isPresent();
    }

    /** 同主体同提交键的既有记录。 */
    public Optional<Prior> previous(String subject, String key) {
        return jdbc.sql("""
                SELECT context_key,event_type,faq_id,faq_version,category_id,topic_code
                FROM kb_feedback_event WHERE subject_key=:subject AND event_key=:key
                """).param("subject", subject).param("key", key).query(Prior.class).optional();
    }

    /** 同一阅读或搜索上下文，同类型只能计入一次。 */
    public boolean seen(String subject, String context, String type) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM kb_feedback_event WHERE subject_key=:subject AND context_key=:context
                    AND event_type=:type
                """).param("subject", subject).param("context", context).param("type", type)
                .query(Long.class).single() != 0;
    }

    /** 按脱敏主体在短窗口内限量。 */
    public long recent(String subject, Instant since) {
        return jdbc.sql("SELECT COUNT(*) FROM kb_feedback_event WHERE subject_key=:subject AND created_at>=:since")
                .param("subject", subject).param("since", KnowledgeRowMappers.utc(since)).query(Long.class).single();
    }

    /** 保存可信阅读范围和固定隐私主题。 */
    public void insert(Scope scope, String eventKey, String eventType, Instant now) {
        jdbc.sql("""
                INSERT INTO kb_feedback_event(subject_key,event_key,context_key,event_type,faq_id,faq_version,
                    category_id,topic_code,created_at) VALUES(:subject,:key,:context,:type,:faq,:version,:category,
                    :topic,:created)
                """).param("subject", scope.subject()).param("key", eventKey).param("context", scope.context())
                .param("type", eventType).param("faq", scope.faqId()).param("version", scope.version())
                .param("category", scope.categoryId()).param("topic", scope.topic()).param("created", KnowledgeRowMappers.utc(now))
                .update();
    }

    /** 汇总采用时间窗及分类分组，不返回一条原始事件。 */
    public List<StatRow> stats(Instant from, Instant to) {
        return jdbc.sql("""
                SELECT event_type,category_id,topic_code,COUNT(*) AS total FROM kb_feedback_event
                WHERE created_at>=:from AND created_at<:to GROUP BY event_type,category_id,topic_code
                ORDER BY event_type,total DESC,category_id,topic_code
                """).param("from", KnowledgeRowMappers.utc(from)).param("to", KnowledgeRowMappers.utc(to))
                .query(StatRow.class).list();
    }
}

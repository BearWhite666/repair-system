package edu.campus.repair.mapper;

import edu.campus.repair.entity.KnowledgeRows.FaqRow;
import edu.campus.repair.entity.KnowledgeRows.PublicAction;
import edu.campus.repair.entity.KnowledgeRows.PublicStep;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 公开读统一以权威激活版本和启用分类为边界。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeReadMapper {
    private static final String PUBLISHED = """
            FROM kb_entry e
            JOIN kb_entry_version v ON v.entry_id=e.id AND v.version=e.active_version AND v.published_at IS NOT NULL
            JOIN category c ON c.id=v.primary_category_id AND c.status='ENABLED'
            WHERE e.kind='FAQ' AND e.lifecycle='PUBLISHED'
            """;
    private static final String FIELDS = "SELECT e.id,v.version,v.title AS question,v.primary_category_id AS category_id,"
            + "v.answer_text AS answer,v.approved,v.source_reference,v.verification_note ";
    private static final String CATEGORY = " AND (:category = 0 OR v.primary_category_id=:category)";
    private static final String SOURCE_TERMS = """
            SELECT 1 FROM kb_version_term t WHERE t.entry_id=e.id AND t.version=v.version
            """;
    private static final String INDEX_TERMS = """
            SELECT 1 FROM kb_search_term t WHERE t.entry_id=e.id AND t.target_revision=e.projection_revision
            """;
    private static final String READY = """
            EXISTS (SELECT 1 FROM kb_index_job j WHERE j.entry_id=e.id AND j.target_revision=e.projection_revision
                    AND j.status='SYNCED')
            """;
    private final JdbcClient jdbc;

    /** 按范围判断是否必须提示关键词检索回源。 */
    public boolean anyUnsynced(long category) {
        return jdbc.sql("SELECT COUNT(*) " + PUBLISHED + CATEGORY + " AND NOT " + READY)
                .param("category", category).query(Long.class).single() > 0;
    }

    /** 分类可见性按当前表状态验证。 */
    public boolean enabledCategory(long category) {
        return jdbc.sql("SELECT COUNT(*) FROM category WHERE id=:id AND status='ENABLED'")
                .param("id", category).query(Long.class).single() == 1;
    }

    /** 主查询和总数共享搜索谓词，使用 LOCATE 将通配字符按字面匹配。 */
    public long count(long category, String q, boolean sourceOnly) {
        return keywords("SELECT COUNT(*) " + PUBLISHED + CATEGORY, category, q, sourceOnly)
                .query(Long.class).single();
    }

    /** 优先精确、前缀、正向子串，再匹配自然语言中出现的完整关键词。 */
    public List<FaqRow> search(long category, String q, boolean sourceOnly, int size, long offset) {
        String order = q.isEmpty() ? " ORDER BY v.sort_order,e.id"
                : " ORDER BY CASE WHEN " + ranked(" = :q", sourceOnly)
                    + " THEN 0 WHEN " + ranked(" START", sourceOnly) + " THEN 1 WHEN " + ranked(" FORWARD", sourceOnly)
                    + " THEN 2 WHEN " + compare("v.normalized_title", " REVERSE") + " THEN 3 ELSE 4 END,v.sort_order,e.id";
        return keywords(FIELDS + PUBLISHED + CATEGORY, category, q, sourceOnly, order + " LIMIT :size OFFSET :offset")
                .param("size", size).param("offset", offset).query(FaqRow.class).list();
    }

    /** 热门仅使用当前版本近三十日的真实打开次数且不暴露账号。 */
    public List<FaqRow> popular(long category, Instant since, int size, long offset) {
        return jdbc.sql(FIELDS + PUBLISHED + CATEGORY + """
                 ORDER BY (SELECT COUNT(*) FROM kb_feedback_event f WHERE f.event_type='VIEW'
                           AND f.faq_id=e.id AND f.faq_version=v.version AND f.created_at>=:since) DESC,
                          v.sort_order,e.id LIMIT :size OFFSET :offset
                """).param("category", category).param("since", KnowledgeRowMappers.utc(since))
                .param("size", size).param("offset", offset).query(FaqRow.class).list();
    }

    /** 直链永远读取当前可见版本，停用后不可读。 */
    public Optional<FaqRow> detail(long id) {
        return jdbc.sql(FIELDS + PUBLISHED + " AND e.id=:id")
                .param("id", id).query(FaqRow.class).optional();
    }

    /** 返回绑定总数，部分动作不安全时整套抑制。 */
    public long expectedSteps(long id, int version) {
        return jdbc.sql("SELECT COUNT(*) FROM kb_version_action WHERE entry_id=:id AND version=:version")
                .param("id", id).param("version", version).query(Long.class).single();
    }

    /** 同一快照内复核当前动作、固定版本、批准、分类和无专业工具。 */
    public List<PublicStep> eligibleSteps(long id, int version, long category) {
        return jdbc.sql("""
                SELECT r.step_order,r.inline_template,a.id AS action_id,av.version AS action_version,av.action_template,av.action_risk,
                       av.tools_used,av.user_doable,av.approved
                FROM kb_version_action r
                LEFT JOIN kb_entry a ON a.id=r.action_id AND a.kind='ACTION' AND a.lifecycle='PUBLISHED'
                    AND a.active_version=r.action_version
                LEFT JOIN kb_entry_version av ON av.entry_id=a.id AND av.version=a.active_version
                    AND av.published_at IS NOT NULL AND av.action_risk='LOW'
                    AND av.tools_used='' AND av.approved=1 AND av.user_doable=1
                LEFT JOIN category pc ON pc.id=av.primary_category_id AND pc.status='ENABLED'
                LEFT JOIN kb_version_category s ON s.entry_id=av.entry_id AND s.version=av.version
                    AND s.category_id=:category
                LEFT JOIN category c ON c.id=s.category_id AND c.status='ENABLED'
                WHERE r.entry_id=:id AND r.version=:version
                  AND ((r.inline_template IS NOT NULL AND r.action_id IS NULL AND r.action_version IS NULL
                         AND EXISTS (SELECT 1 FROM kb_entry_version fv WHERE fv.entry_id=r.entry_id
                                     AND fv.version=r.version AND fv.approved=1 AND fv.published_at IS NOT NULL))
                       OR (r.inline_template IS NULL AND pc.id IS NOT NULL AND c.id IS NOT NULL))
                ORDER BY r.step_order
                """).param("id", id).param("version", version).param("category", category)
                .query((row, number) -> new PublicStep(row.getInt("step_order"), row.getString("inline_template"),
                        row.getObject("action_id", Long.class), row.getObject("action_version", Integer.class),
                        row.getString("action_template"), row.getString("action_risk"), row.getString("tools_used"),
                        row.getBoolean("user_doable"), row.getBoolean("approved"))).list();
    }

    /** 单项当前安全动作读取，供后续只读知识适配复用。 */
    public Optional<PublicAction> allowedAction(long id, long category) {
        return jdbc.sql("""
                SELECT a.id AS action_id,v.version AS action_version,v.action_template,v.action_risk,
                       v.tools_used,v.user_doable,v.approved FROM kb_entry a
                JOIN kb_entry_version v ON v.entry_id=a.id AND v.version=a.active_version
                    AND v.published_at IS NOT NULL AND v.action_risk='LOW'
                    AND v.tools_used='' AND v.approved=1 AND v.user_doable=1
                JOIN category pc ON pc.id=v.primary_category_id AND pc.status='ENABLED'
                JOIN kb_version_category s ON s.entry_id=a.id AND s.version=v.version AND s.category_id=:category
                JOIN category c ON c.id=s.category_id AND c.status='ENABLED'
                WHERE a.id=:id AND a.kind='ACTION' AND a.lifecycle='PUBLISHED'
                """).param("id", id).param("category", category).query(PublicAction.class).optional();
    }

    /** count 使用不分页的同一参数条件。 */
    private JdbcClient.StatementSpec keywords(String sql, long category, String q, boolean sourceOnly) {
        return keywords(sql, category, q, sourceOnly, "");
    }

    /** 非空词启用条件，SQL 结构只由代码常量生成。 */
    private JdbcClient.StatementSpec keywords(String sql, long category, String q, boolean sourceOnly, String end) {
        if (q.isEmpty()) {
            return jdbc.sql(sql + end).param("category", category);
        }
        return jdbc.sql(sql + " AND (" + ranked(" CONTAINS", sourceOnly) + ")" + end)
                .param("category", category).param("q", q);
    }

    /** 对标题与当前有效投影或相同版本源词应用同一排序比较。 */
    private String ranked(String mode, boolean sourceOnly) {
        String title = compare("v.normalized_title", mode);
        String keyword = " AND " + compare("t.normalized_term", mode) + ")";
        if (sourceOnly) {
            return title + " OR EXISTS (" + SOURCE_TERMS + keyword;
        }
        return title + " OR (" + READY + " AND EXISTS (" + INDEX_TERMS + keyword
                + ") OR (NOT " + READY + " AND EXISTS (" + SOURCE_TERMS + keyword + ")";
    }

    /** 稳定的比较顺序，不参与生成任意 SQL。 */
    private String compare(String column, String mode) {
        return switch (mode) {
            case " = :q" -> column + mode;
            case " START" -> "LOCATE(:q," + column + ")=1";
            case " FORWARD" -> "LOCATE(:q," + column + ")>0";
            case " REVERSE" -> "(CHAR_LENGTH(" + column + ")>=2 AND LOCATE(" + column + ",:q)>0)";
            default -> "(" + compare(column, " FORWARD") + " OR " + compare(column, " REVERSE") + ")";
        };
    }
}

package edu.campus.repair.mapper;

import edu.campus.repair.entity.KnowledgeRows.Entry;
import edu.campus.repair.entity.KnowledgeRows.Reference;
import edu.campus.repair.entity.KnowledgeRows.SnapshotStep;
import edu.campus.repair.entity.KnowledgeRows.Version;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** 管理写模型只允许新增快照、CAS 移动指针和保留历史。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeAdminMapper {
    private static final String PAGE_SOURCE = """
            FROM kb_entry e JOIN kb_entry_version v ON v.entry_id=e.id
                AND v.version=COALESCE(e.draft_version,e.active_version,e.latest_version)
            WHERE e.kind=:kind AND e.lifecycle<>'DELETED'
                AND (:status='' OR e.lifecycle=:status)
                AND (:category=0 OR v.primary_category_id=:category)
                AND (:q='' OR LOCATE(:q,v.normalized_title)>0)
            """;
    private final JdbcClient jdbc;

    /** 分页和 count 共享可见管理状态；草稿优先显示其保存内容。 */
    public List<Entry> page(String kind, String status, long category, String q, int size, long offset) {
        return listQuery("SELECT e.* " + PAGE_SOURCE + " ORDER BY e.updated_at DESC,e.id DESC LIMIT :size OFFSET :off",
                kind, status, category, q).param("size", size).param("off", offset).query(KnowledgeRowMappers::entry).list();
    }

    /** 计算与管理分页相同的匹配总数。 */
    public long count(String kind, String status, long category, String q) {
        return listQuery("SELECT COUNT(*) " + PAGE_SOURCE, kind, status, category, q).query(Long.class).single();
    }

    /** 读取入口行，调用者判断类型和删除标记。 */
    public Optional<Entry> entry(long id) {
        return jdbc.sql("SELECT * FROM kb_entry WHERE id=:id").param("id", id).query(KnowledgeRowMappers::entry).optional();
    }

    /** 统一按 ID 顺序锁住批内引用条目；未找到由服务判定。 */
    public List<Entry> lockEntries(List<Long> ids) {
        return jdbc.sql("SELECT * FROM kb_entry WHERE id IN (:ids) ORDER BY id FOR UPDATE")
                .param("ids", ids).query(KnowledgeRowMappers::entry).list();
    }

    /** 分类锁序先于条目，用于跨两个名称预留字段的原子校验。 */
    public List<Long> lockCategories(List<Long> ids) {
        return jdbc.sql("SELECT id FROM category WHERE id IN (:ids) AND status='ENABLED' ORDER BY id FOR UPDATE")
                .param("ids", ids).query(Long.class).list();
    }

    /** 对外仍在使用的名字和其他草稿名字都不能被抢占。 */
    public boolean nameTaken(String kind, long category, String name, long except) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM kb_entry WHERE kind=:kind AND id<>:id AND lifecycle<>'DELETED'
                  AND ((primary_category_id=:category AND normalized_name=:name)
                       OR (draft_category_id=:category AND draft_normalized_name=:name))
                """).param("kind", kind).param("id", except).param("category", category).param("name", name)
                .query(Long.class).single() != 0;
    }

    /** 创建尚未发布的条目；版本 1 与入口在同一事务写入。 */
    public long create(String kind, long category, String name, int sort, Instant now) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO kb_entry(kind,lifecycle,revision,latest_version,draft_version,primary_category_id,
                    normalized_name,draft_category_id,draft_normalized_name,sort_order,created_at,updated_at)
                VALUES(:kind,'DRAFT',1,1,1,:category,:name,:category,:name,:sort,:now,:now)
                """).param("kind", kind).param("category", category).param("name", name)
                .param("sort", sort).param("now", KnowledgeRowMappers.utc(now)).update(keys, "id");
        return Objects.requireNonNull(keys.getKey(), "知识条目主键").longValue();
    }

    /** 草稿只换草稿指针；发布版和投影代数保持不变。 */
    public int draft(Entry prior, Version v, Instant now) {
        return forEntry("""
                UPDATE kb_entry SET latest_version=:version,draft_version=:version,draft_category_id=:category,
                    draft_normalized_name=:name,revision=revision+1,updated_at=:now,
                    normalized_name=CASE WHEN lifecycle='DRAFT' THEN :name ELSE normalized_name END,
                    primary_category_id=CASE WHEN lifecycle='DRAFT' THEN :category ELSE primary_category_id END
                WHERE id=:id AND revision=:revision
                """, prior).param("version", v.version()).param("category", v.primaryCategoryId())
                .param("name", v.normalizedTitle()).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 原子换发布版本并转移正式名称预留。 */
    public int publish(Entry prior, Version v, boolean clearDraft, Instant now) {
        String draft = clearDraft ? ",draft_version=NULL,draft_normalized_name=NULL,draft_category_id=NULL" : "";
        return forEntry("""
                UPDATE kb_entry SET latest_version=:version,active_version=:version,
                    primary_category_id=:category,normalized_name=:name,sort_order=:sort,lifecycle='PUBLISHED',
                    projection_revision=revision+1,revision=revision+1,updated_at=:now
                """ + draft + " WHERE id=:id AND revision=:revision", prior)
                .param("version", v.version()).param("category", v.primaryCategoryId()).param("name", v.normalizedTitle())
                .param("sort", v.sortOrder()).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 下线同时更新投影代数并保留记录供恢复。 */
    public int disable(Entry prior, Instant now) {
        return forEntry("""
                UPDATE kb_entry SET active_version=NULL,lifecycle='DISABLED',projection_revision=revision+1,
                    revision=revision+1,updated_at=:now WHERE id=:id AND revision=:revision
                """, prior).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 逻辑删除未公开草稿，释放名称预留，不清除版本历史。 */
    public int delete(Entry prior, Instant now) {
        return forEntry("""
                UPDATE kb_entry SET lifecycle='DELETED',draft_version=NULL,normalized_name=NULL,draft_category_id=NULL,
                    draft_normalized_name=NULL,revision=revision+1,updated_at=:now WHERE id=:id AND revision=:revision
                """, prior).param("now", KnowledgeRowMappers.utc(now)).update();
    }

    /** 读取不可变版本，只接受服务端已选择的版本。 */
    public Optional<Version> version(long id, int version) {
        return jdbc.sql("SELECT * FROM kb_entry_version WHERE entry_id=:id AND version=:version")
                .param("id", id).param("version", version).query(KnowledgeRowMappers::version).optional();
    }

    /** 返回最多一百个近期已发布版本，避免无界响应。 */
    public List<Version> history(long id) {
        return jdbc.sql("""
                SELECT * FROM kb_entry_version WHERE entry_id=:id AND published_at IS NOT NULL
                ORDER BY version DESC LIMIT 100
                """).param("id", id).query(KnowledgeRowMappers::version).list();
    }

    /** 包括曾发布的历史和曾有的引用，决定能否删除。 */
    public boolean deletionProtected(long id) {
        return jdbc.sql("""
                SELECT (SELECT COUNT(*) FROM kb_entry_version WHERE entry_id=:id AND published_at IS NOT NULL)
                    + (SELECT COUNT(*) FROM kb_version_action WHERE action_id=:id)
                    + (SELECT COUNT(*) FROM kb_feedback_event WHERE faq_id=:id)
                """).param("id", id).query(Long.class).single() != 0;
    }

    /** 只读指定快照的适用分类。 */
    public List<Long> categories(long id, int version) {
        return base("SELECT category_id FROM kb_version_category WHERE entry_id=:id AND version=:version"
                + " ORDER BY category_id", id, version).query(Long.class).list();
    }

    /** FAQ 步骤以绑定顺序读取。 */
    public List<Reference> references(long id, int version) {
        return base("SELECT action_id,action_version FROM kb_version_action WHERE entry_id=:id AND version=:version"
                + " AND action_id IS NOT NULL ORDER BY step_order", id, version).query(Reference.class).list();
    }

    /** 完整有序快照，内联不作为引用。 */
    public List<SnapshotStep> steps(long id, int version) {
        return base("SELECT action_id,action_version,inline_template FROM kb_version_action WHERE entry_id=:id AND version=:version"
                + " ORDER BY step_order", id, version).query(SnapshotStep.class).list();
    }

    /** 管理关键词去重且不混入原始用户查询文本。 */
    public List<String> terms(long id, int version) {
        return base("SELECT normalized_term FROM kb_version_term WHERE entry_id=:id AND version=:version"
                + " ORDER BY normalized_term", id, version).query(String.class).list();
    }

    /** 新增只读快照及其子记录，失败与入口指针一起回滚。 */
    public void addVersion(Version v, List<Long> categories, List<String> terms, List<SnapshotStep> actions) {
        base("""
                INSERT INTO kb_entry_version(entry_id,version,title,normalized_title,primary_category_id,
                    sort_order,source_reference,verification_note,action_template,action_risk,tools_used,user_doable,
                    approved,author_id,created_at,published_at,answer_text)
                VALUES(:id,:version,:title,:normal,:category,:sort,:source,:verification,:template,:risk,:tools,:doable,
                    :approved,:author,:created,:published,:answer)
                """, v.entryId(), v.version()).param("title", v.title()).param("normal", v.normalizedTitle())
                .param("category", v.primaryCategoryId()).param("sort", v.sortOrder())
                .param("source", v.sourceReference()).param("verification", v.verificationNote())
                .param("template", v.actionTemplate()).param("risk", v.actionRisk()).param("tools", v.toolsUsed())
                .param("doable", v.userDoable()).param("approved", v.approved()).param("author", v.authorId())
                .param("created", KnowledgeRowMappers.utc(v.createdAt()))
                .param("published", v.publishedAt() == null ? null : KnowledgeRowMappers.utc(v.publishedAt()))
                .param("answer", v.answer()).update();
        for (long category : categories) {
            base("INSERT INTO kb_version_category(entry_id,version,category_id) VALUES(:id,:version,:category)",
                    v.entryId(), v.version()).param("category", category).update();
        }
        for (String term : terms) {
            base("INSERT INTO kb_version_term(entry_id,version,normalized_term) VALUES(:id,:version,:term)",
                    v.entryId(), v.version()).param("term", term).update();
        }
        for (int idx = 0; idx < actions.size(); idx++) {
            SnapshotStep action = actions.get(idx);
            base("""
                    INSERT INTO kb_version_action(entry_id,version,step_order,action_id,action_version,inline_template)
                    VALUES(:id,:version,:step,:action,:actionVersion,:inlineTemplate)
                    """, v.entryId(), v.version()).param("step", idx + 1).param("action", action.actionId())
                    .param("actionVersion", action.actionVersion()).param("inlineTemplate", action.inlineTemplate()).update();
        }
    }

    /** 管理列表筛选参数统一绑定。 */
    private JdbcClient.StatementSpec listQuery(String sql, String kind, String status, long category, String q) {
        return jdbc.sql(sql).param("kind", kind).param("status", status).param("category", category).param("q", q);
    }

    /** 用入口版本做条件回写。 */
    private JdbcClient.StatementSpec forEntry(String sql, Entry entry) {
        return jdbc.sql(sql).param("id", entry.id()).param("revision", entry.revision());
    }

    /** 绑定版本组合主键。 */
    private JdbcClient.StatementSpec base(String sql, long id, int version) {
        return jdbc.sql(sql).param("id", id).param("version", version);
    }
}

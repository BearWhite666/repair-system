package edu.campus.repair.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.ActionRef;
import edu.campus.repair.common.dto.KnowledgeModels.AdminDetail;
import edu.campus.repair.common.dto.KnowledgeModels.DraftRequest;
import edu.campus.repair.common.dto.KnowledgeModels.EventType;
import edu.campus.repair.common.dto.KnowledgeModels.FeedbackRequest;
import edu.campus.repair.common.dto.KnowledgeModels.Kind;
import edu.campus.repair.common.dto.KnowledgeModels.SearchRequest;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.mapper.AuditLogMapper;
import edu.campus.repair.mapper.KnowledgeAdminMapper;
import edu.campus.repair.mapper.KnowledgeFeedbackMapper;
import edu.campus.repair.mapper.KnowledgeIndexMapper;
import edu.campus.repair.mapper.KnowledgeReadMapper;
import edu.campus.repair.util.KnowledgeFeedbackToken;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 真实 H2 事务、权限、审计、发布与反馈边界，不创建任何 Redis/MQ/网络客户端。 */
@SpringJUnitConfig(KnowledgeContractTest.Config.class)
@TestPropertySource(properties = "app.jwt.secret=isolated-synthetic-knowledge-key-0123456789")
class KnowledgeContractTest {
    private static final CurrentUser ADMIN = new CurrentUser(101, "admin-kb", "管理员", List.of("ADMIN"), List.of(), false);
    private static final CurrentUser REPORTER = new CurrentUser(102, "reporter-kb", "报修人", List.of("REPORTER"), List.of(), false);
    @Autowired private JdbcTemplate db;
    @Autowired private KnowledgeAdminService admin;
    @Autowired private FaqQueryService faq;
    @Autowired private KnowledgeIndexService index;
    @Autowired private KnowledgeImportService imports;

    /** 不启动应用、自动调度或任何外部服务。 */
    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    @Import({KnowledgeAdminMapper.class, KnowledgeReadMapper.class, KnowledgeFeedbackMapper.class, KnowledgeIndexMapper.class,
        KnowledgeAdminService.class, KnowledgeSafetyPolicy.class, PublishedKnowledgeReader.class, FaqQueryService.class,
        KnowledgeFeedbackToken.class, KnowledgeIndexService.class, AuditLogMapper.class, DatabaseAuditService.class,
        DatabaseSecurityAuditReporter.class, KnowledgeImportService.class})
    static class Config {
        /** 专属内存库，使用真实 SQL 初始化。 */
        @Bean
        DataSource dataSource() {
            var ds = new DriverManagerDataSource("jdbc:h2:mem:knowledge_contract;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                    + "NON_KEYWORDS=ROLE;DB_CLOSE_DELAY=-1", "sa", "");
            new ResourceDatabasePopulator(new ClassPathResource("schema-test.sql")).execute(ds);
            return ds;
        }

        /** 绑定独立 H2 事务。 */
        @Bean
        PlatformTransactionManager transactionManager(DataSource ds) {
            return new DataSourceTransactionManager(ds);
        }

        /** 参数化数据库访问。 */
        @Bean
        JdbcClient client(DataSource ds) {
            return JdbcClient.create(ds);
        }

        /** 合成夹具与断言。 */
        @Bean
        JdbcTemplate jdbc(DataSource ds) {
            return new JdbcTemplate(ds);
        }

        /** 可序列化审计投影。 */
        @Bean
        ObjectMapper json() {
            return new ObjectMapper().findAndRegisterModules();
        }

        /** 稳定 UTC 时钟。 */
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    /** 每次仅清理本测试专属内存库，并建立可信操作人上下文。 */
    @BeforeEach
    void seed() {
        for (String table : List.of("kb_feedback_event", "kb_search_term", "kb_index_job", "kb_version_action",
                "kb_version_term", "kb_version_category", "kb_entry_version", "kb_entry", "audit_log", "category", "user_account")) {
            db.update("DELETE FROM " + table);
        }
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(101,'kb-admin','unused','ACTIVE')");
        db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(102,'kb-user','unused','ACTIVE')");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(ADMIN, null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    /** 防止线程本地身份跨测试泄露。 */
    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    /** 草稿隔离；安全引用撤回后立刻屏蔽整组动作；停用后直链不可读。 */
    @Test
    void publicationAndWithdrawal() {
        AdminDetail a = publish(Kind.ACTION, action());
        AdminDetail f = admin.create(ADMIN, Kind.FAQ, faqDraft("灯不亮", List.of(ref(a)), null));
        assertThatThrownBy(() -> faq.detail(REPORTER.id(), f.entry().id(), "read1")).isInstanceOf(BizException.class);
        AdminDetail published = admin.publish(ADMIN, Kind.FAQ, id(f), f.entry().revision());
        assertThat(faq.detail(REPORTER.id(), f.entry().id(), "read1").steps()).hasSize(1);
        AdminDetail draft = admin.saveDraft(ADMIN, Kind.FAQ, id(published), faqDraft("另一个问题", List.of(ref(a)), published.entry().revision()));
        assertThat(faq.detail(REPORTER.id(), f.entry().id(), "read2").question()).isEqualTo("灯不亮");
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, faqDraft("灯不亮", List.of(), null))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, faqDraft("另一个问题", List.of(), null))).isInstanceOf(BizException.class);
        admin.disable(ADMIN, Kind.ACTION, id(a), a.entry().revision());
        assertThat(faq.detail(REPORTER.id(), f.entry().id(), "read2").steps()).isEmpty();
        admin.disable(ADMIN, Kind.FAQ, id(draft), draft.entry().revision());
        assertThatThrownBy(() -> faq.detail(REPORTER.id(), f.entry().id(), "read3")).isInstanceOf(BizException.class);
    }

    /** 权威关键词回源、乱序投影和重复反馈均不破坏当前指针。 */
    @Test
    void indexAndFeedback() {
        AdminDetail f = publish(Kind.FAQ, faqDraft("灯不亮", List.of(), null));
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯", 1, 20, "search1")).items()).hasSize(1);
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯", 1, 20, "search1")).degraded()).isTrue();
        var claim = index.claim().get(0);
        index.consume(index.envelope(claim));
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯", 1, 20, "search2")).degraded()).isFalse();
        var detail = faq.detail(REPORTER.id(), f.entry().id(), "context");
        var event = new FeedbackRequest("event-1", EventType.VIEW, detail.feedbackContext());
        assertThat(faq.feedback(REPORTER.id(), event).recorded()).isTrue();
        assertThat(faq.feedback(REPORTER.id(), event).recorded()).isFalse();
        assertThat(faq.feedback(REPORTER.id(), new FeedbackRequest("event-2", EventType.VIEW, detail.feedbackContext())).recorded()).isFalse();
        assertThatThrownBy(() -> faq.feedback(ADMIN.id(), event)).isInstanceOf(BizException.class);
        assertThat(db.queryForObject("SELECT event_key FROM kb_feedback_event", String.class)).isNotEqualTo("event-1");
        admin.disable(ADMIN, Kind.FAQ, id(f), f.entry().revision());
        index.consume(index.envelope(claim));
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯", 1, 20, "search3")).items()).isEmpty();
    }

    /** Restore creates a new revision; old index messages cannot expose a withdrawn version. */
    @Test
    void restoredAndDisabledVersionsNeverResurfaceFromStaleIndex() {
        AdminDetail action = publish(Kind.ACTION, action());
        AdminDetail first = publish(Kind.FAQ, faqDraft("测试照明问题", List.of(ref(action)), null));
        var old = index.claim().stream().filter(c -> c.job().entryId() == id(first)).findFirst().orElseThrow();
        index.consume(index.envelope(old));
        int historical = first.entry().activeVersion();
        AdminDetail disabled = admin.disable(ADMIN, Kind.FAQ, id(first), first.entry().revision());
        index.consume(index.envelope(old));
        assertThatThrownBy(() -> faq.detail(REPORTER.id(), first.entry().id(), "disabled")).isInstanceOf(BizException.class);
        AdminDetail restored = admin.restore(ADMIN, Kind.FAQ, id(first), disabled.entry().revision(), historical);
        assertThat(restored.entry().activeVersion()).isGreaterThan(historical);
        assertThat(faq.detail(REPORTER.id(), first.entry().id(), "restored").steps()).hasSize(1);
        admin.disable(ADMIN, Kind.ACTION, id(action), action.entry().revision());
        AdminDetail disabledAgain = admin.disable(ADMIN, Kind.FAQ, id(first), restored.entry().revision());
        assertThatThrownBy(() -> admin.restore(ADMIN, Kind.FAQ, id(first), disabledAgain.entry().revision(), historical))
                .isInstanceOf(BizException.class);
        index.consume(index.envelope(old));
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "测试", 1, 20, "late")).items()).isEmpty();
        assertThatThrownBy(() -> faq.detail(REPORTER.id(), first.entry().id(), "late")).isInstanceOf(BizException.class);
    }

    /** 模拟审计成功行插入失败，业务快照和出箱一并回滚。 */
    @Test
    void rollbackWhenAuditFails() {
        AdminDetail f = admin.create(ADMIN, Kind.FAQ, faqDraft("灯不亮", List.of(), null));
        db.execute("ALTER TABLE audit_log ADD CONSTRAINT kb_test_audit_fail CHECK(action<>'KB_PUBLISH' OR result<>'SUCCESS')");
        try {
            assertThatThrownBy(() -> admin.publish(ADMIN, Kind.FAQ, id(f), f.entry().revision())).isInstanceOf(BizException.class);
            assertThat(admin.detail(ADMIN, Kind.FAQ, id(f)).entry().activeVersion()).isNull();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM kb_index_job", Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='KB_PUBLISH' AND result='FAILURE'", Integer.class))
                    .isEqualTo(1);
        } finally {
            db.execute("ALTER TABLE audit_log DROP CONSTRAINT kb_test_audit_fail");
        }
    }

    /** 非管理员不能调用写服务。 */
    @Test
    void roleBoundary() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(REPORTER, null,
                List.of(new SimpleGrantedAuthority("ROLE_REPORTER"))));
        assertThatThrownBy(() -> admin.create(REPORTER, Kind.FAQ, faqDraft("问题", List.of(), null))).isInstanceOf(BizException.class);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM kb_entry", Integer.class)).isZero();
    }

    /** 导入混合记录只生成合法草稿，公式型文本导出前转义。 */
    @Test
    void importDraftsAndCsvSafety() {
        String csv = "id,expectedRevision,title,primaryCategoryId,categoryIds,sortOrder,keywords,actions,"
                + "sourceReference,verificationNote,actionTemplate,actionRisk,tools,userDoable\n"
                + ",,=formula,10,10,1,灯,,来源,核验,,,,false\n"
                + ",,bad,999,999,1,灯,,来源,核验,,,,false\n";
        var imported = imports.importDrafts(ADMIN, Kind.FAQ, csv.getBytes(StandardCharsets.UTF_8), false);
        assertThat(imported.total()).isEqualTo(2);
        assertThat(imported.saved()).isEqualTo(1);
        assertThat(imported.issues()).hasSize(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM kb_entry WHERE active_version IS NOT NULL", Integer.class)).isZero();
        assertThat(new String(imports.export(ADMIN, Kind.FAQ, null, null), StandardCharsets.UTF_8)).contains("'=formula");
    }

    /** 发布合成主题。 */
    private AdminDetail publish(Kind kind, DraftRequest request) {
        AdminDetail draft = admin.create(ADMIN, kind, request);
        return admin.publish(ADMIN, kind, id(draft), draft.entry().revision());
    }

    /** 读取 ID。 */
    private long id(AdminDetail detail) {
        return Long.parseLong(detail.entry().id());
    }

    /** 安全观察动作草稿。 */
    private DraftRequest action() {
        return new DraftRequest(null, "内部观察", "10", List.of("10"), 1, List.of(), List.of(),
                "合成来源", "合成核验", "OBSERVE_VISIBLE_STATUS", "LOW", List.of(), true, true);
    }

    /** 仅合成 FAQ 存根。 */
    private DraftRequest faqDraft(String title, List<ActionRef> refs, Integer expected) {
        return new DraftRequest(expected, title, "10", List.of("10"), 2, List.of("灯"), refs,
                "合成来源", "合成核验", null, null, List.of(), false, true);
    }

    /** 固定动作版本。 */
    private ActionRef ref(AdminDetail detail) {
        return new ActionRef(detail.entry().id(), detail.entry().activeVersion());
    }
}

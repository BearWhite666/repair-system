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
import edu.campus.repair.common.dto.KnowledgeModels.StepInput;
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
        AdminDetail f = admin.create(ADMIN, Kind.FAQ, faqDraft("灯不亮", List.of(), null));
        assertThatThrownBy(() -> faq.detail(REPORTER.id(), f.entry().id(), "read1")).isInstanceOf(BizException.class);
        AdminDetail published = admin.publish(ADMIN, Kind.FAQ, id(f), f.entry().revision());
        var publicFaq = faq.detail(REPORTER.id(), f.entry().id(), "read1");
        assertThat(publicFaq.answer()).isEqualTo("请通过校园报修系统提交故障。");
        assertThat(publicFaq.steps()).isEmpty();
        assertThat(publicFaq.notice()).isNull();
        AdminDetail draft = admin.saveDraft(ADMIN, Kind.FAQ, id(published),
                answerDraft("另一个问题", "重新连接校园网。", published.entry().revision(), true));
        assertThat(faq.detail(REPORTER.id(), f.entry().id(), "read2").answer()).isEqualTo(publicFaq.answer());
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, faqDraft("灯不亮", List.of(), null))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, faqDraft("另一个问题", List.of(), null))).isInstanceOf(BizException.class);
        admin.disable(ADMIN, Kind.FAQ, id(draft), draft.entry().revision());
        assertThatThrownBy(() -> faq.detail(REPORTER.id(), f.entry().id(), "read3")).isInstanceOf(BizException.class);
    }

    /** 权威关键词回源、乱序投影和重复反馈均不破坏当前指针。 */
    @Test
    void indexAndFeedback() {
        AdminDetail f = publish(Kind.FAQ, faqDraft("灯不亮", List.of(), null));
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯", 1, 20, "search1")).items()).hasSize(1);
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯", 1, 20, "search1")).degraded()).isTrue();
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "我的灯不亮了", 1, 20, "natural1")).items()).hasSize(1);
        var claim = index.claim().get(0);
        index.consume(index.envelope(claim));
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯", 1, 20, "search2")).degraded()).isFalse();
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "我的灯不亮了", 1, 20, "natural2")).items()).hasSize(1);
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
        AdminDetail first = publish(Kind.FAQ, faqDraft("灯具状态异常", List.of(), null));
        var old = index.claim().stream().filter(c -> c.job().entryId() == id(first)).findFirst().orElseThrow();
        index.consume(index.envelope(old));
        int historical = first.entry().activeVersion();
        AdminDetail disabled = admin.disable(ADMIN, Kind.FAQ, id(first), first.entry().revision());
        index.consume(index.envelope(old));
        assertThatThrownBy(() -> faq.detail(REPORTER.id(), first.entry().id(), "disabled")).isInstanceOf(BizException.class);
        AdminDetail restored = admin.restore(ADMIN, Kind.FAQ, id(first), disabled.entry().revision(), historical);
        assertThat(restored.entry().activeVersion()).isGreaterThan(historical);
        assertThat(faq.detail(REPORTER.id(), first.entry().id(), "restored").answer()).isEqualTo(first.published().answer());
        admin.disable(ADMIN, Kind.FAQ, id(first), restored.entry().revision());
        index.consume(index.envelope(old));
        assertThat(faq.search(REPORTER.id(), new SearchRequest("10", "灯具", 1, 20, "late")).items()).isEmpty();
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

    /** V23 历史引用保留内部顺序，停用动作不阻止无正文历史恢复。 */
    @Test
    void oldStepsRemainReadOnlyAndNeverPublic() {
        db.update("""
                INSERT INTO kb_entry(id,kind,lifecycle,revision,latest_version,primary_category_id,normalized_name,created_at,updated_at)
                VALUES(901,'ACTION','DISABLED',1,1,10,'旧动作','2026-01-01','2026-01-01')
                """);
        db.update("""
                INSERT INTO kb_entry(id,kind,lifecycle,revision,latest_version,active_version,primary_category_id,normalized_name,
                    created_at,updated_at)
                VALUES(902,'FAQ','PUBLISHED',1,1,1,10,'旧问题','2026-01-01','2026-01-01')
                """);
        db.update("""
                INSERT INTO kb_entry_version(entry_id,version,title,normalized_title,primary_category_id,source_reference,
                    verification_note,approved,author_id,created_at,published_at)
                VALUES(901,1,'旧动作','旧动作',10,'source','verify',1,101,'2026-01-01','2026-01-01'),
                      (902,1,'旧问题','旧问题',10,'source','verify',1,101,'2026-01-01','2026-01-01')
                """);
        db.update("INSERT INTO kb_version_category(entry_id,version,category_id) VALUES(902,1,10)");
        db.update("INSERT INTO kb_version_action(entry_id,version,step_order,action_id,action_version) VALUES(902,1,1,901,1)");
        db.update("""
                INSERT INTO kb_version_action(entry_id,version,step_order,inline_template) VALUES(902,1,2,'OBSERVE_LOCATION')
                """);
        var initial = admin.detail(ADMIN, Kind.FAQ, 902);
        assertThat(initial.published().steps()).hasSize(2);
        assertThat(admin.detail(ADMIN, Kind.ACTION, 901).entry().status()).isEqualTo("DISABLED");
        var publicFaq = faq.detail(REPORTER.id(), "902", "old");
        assertThat(publicFaq.answer()).isNull();
        assertThat(publicFaq.steps()).isEmpty();
        assertThat(publicFaq.selfHelpAllowed()).isFalse();
        assertThat(publicFaq.notice()).isEqualTo("暂无解决说明，可直接报修。");
        assertThatThrownBy(() -> admin.restore(ADMIN, Kind.ACTION, 901, 1, 1)).isInstanceOf(BizException.class);
        var disabled = admin.disable(ADMIN, Kind.FAQ, 902, 1);
        var restored = admin.restore(ADMIN, Kind.FAQ, 902, disabled.entry().revision(), 1);
        assertThat(restored.published().steps()).containsExactlyElementsOf(initial.published().steps());
        assertThat(faq.detail(REPORTER.id(), "902", "old-restored").answer()).isNull();
        var draft = admin.saveDraft(ADMIN, Kind.FAQ, 902,
                answerDraft("旧问题", "重新连接校园网。", restored.entry().revision(), true));
        var current = admin.publish(ADMIN, Kind.FAQ, 902, draft.entry().revision());
        assertThat(current.published().steps()).isEmpty();
        assertThat(faq.detail(REPORTER.id(), "902", "new").answer()).isEqualTo("重新连接校园网。");
        assertThat(admin.versions(ADMIN, Kind.FAQ, 902)).anySatisfy(v ->
                assertThat(v.steps()).containsExactlyElementsOf(initial.published().steps()));
    }

    /** 普通正文与危险场景、旧步骤和未批准草稿的校验。 */
    @Test
    void ordinaryAnswerAndPublicationSafety() {
        var blank = admin.create(ADMIN, Kind.FAQ, answerDraft("待补正文", null, null, true));
        assertThatThrownBy(() -> admin.publish(ADMIN, Kind.FAQ, id(blank), blank.entry().revision()))
                .isInstanceOf(BizException.class);
        var unsafe = admin.create(ADMIN, Kind.FAQ, answerDraft("灯具异常", "拆开开关，重新接线。", null, true));
        assertThatThrownBy(() -> admin.publish(ADMIN, Kind.FAQ, id(unsafe), unsafe.entry().revision()))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, answerDraft("HTML", "<script>alert(1)</script>", null, true)))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, answerDraft("超长", "字".repeat(2001), null, true)))
                .isInstanceOf(BizException.class);
        var unapproved = admin.create(ADMIN, Kind.FAQ, answerDraft("未核验", "打开WiFi设置。", null, false));
        assertThatThrownBy(() -> admin.publish(ADMIN, Kind.FAQ, id(unapproved), unapproved.entry().revision()))
                .isInstanceOf(BizException.class);
        var dangerousBody = admin.create(ADMIN, Kind.FAQ, answerDraft("设备异常", "如发现设备冒烟，请靠近设备检查现场。", null, true));
        assertThatThrownBy(() -> admin.publish(ADMIN, Kind.FAQ, id(dangerousBody), dangerousBody.entry().revision()))
                .isInstanceOf(BizException.class);
        var safeCable = publish(Kind.FAQ, answerDraft("校园网络连接", "重新连接线缆，打开WiFi设置。", null, true));
        assertThat(safeCable.published().answer()).contains("连接线缆");
        var normal = publish(Kind.FAQ, answerDraft("校园网络异常", "打开WiFi设置，重新连接校园网。\n不要自行拆卸设备。", null, true));
        assertThat(faq.detail(REPORTER.id(), normal.entry().id(), "normal").answer())
                .isEqualTo("打开WiFi设置，重新连接校园网。\n不要自行拆卸设备。");
        var danger = publish(Kind.FAQ, answerDraft("漏电", "请远离危险区域并立即报修。", null, true));
        var dangerDetail = faq.detail(REPORTER.id(), danger.entry().id(), "danger");
        assertThat(dangerDetail.answer()).isNull();
        assertThat(dangerDetail.notice()).isEqualTo("请远离危险区域并立即报修。");
        var oldAction = new DraftRequest(null, "旧动作", "10", null, 0, List.of(), List.of(), "source", "verify",
                "OBSERVE_LOCATION", "LOW", List.of(), true, true);
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.ACTION, oldAction)).isInstanceOf(BizException.class);
        var oldStep = new DraftRequest(null, "旧步骤", "10", null, 0, List.of(), null, "source", "verify", null,
                null, List.of(), false, true, List.of(new StepInput("INLINE", "OBSERVE_LOCATION", null, null)), "正文");
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, oldStep)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> admin.create(ADMIN, Kind.FAQ, faqDraft("旧引用", List.of(new ActionRef("901", 1)), null)))
                .isInstanceOf(BizException.class);
    }

    /** 新版正文支持多行及公式防护可逆，旧含动作输入逐行拒绝。 */
    @Test
    void answerImportExportRoundTripAndLegacyRejection() {
        String md = "# Knowledge\ntitle: 网络问题\nprimaryCategoryId: 10\n"
                + "answer: \"打开WiFi设置。\\n重新连接校园网。\"\n";
        var imported = imports.importDrafts(ADMIN, Kind.FAQ, md.getBytes(StandardCharsets.UTF_8), true);
        assertThat(imported.saved()).isEqualTo(1);
        var rows = admin.page(ADMIN, Kind.FAQ, "DRAFT", "", null, 1, 20).items();
        var detail = admin.detail(ADMIN, Kind.FAQ, Long.parseLong(rows.get(0).id()));
        assertThat(detail.draft().approved()).isFalse();
        assertThat(detail.draft().answer()).isEqualTo("打开WiFi设置。\n重新连接校园网。");
        String csv = new String(imports.export(ADMIN, Kind.FAQ, null, null), StandardCharsets.UTF_8);
        assertThat(csv.lines().findFirst().orElseThrow()).contains("\"answer\"").doesNotContain("actions");
        var roundTrip = imports.importDrafts(ADMIN, Kind.FAQ, csv.getBytes(StandardCharsets.UTF_8), false);
        assertThat(roundTrip.saved()).isEqualTo(1);
        var reloaded = admin.detail(ADMIN, Kind.FAQ, Long.parseLong(detail.entry().id()));
        assertThat(reloaded.entry().revision()).isGreaterThan(detail.entry().revision());
        assertThat(reloaded.entry().activeVersion()).isNull();
        assertThat(reloaded.draft().approved()).isFalse();
        assertThat(reloaded.draft().answer()).isEqualTo(detail.draft().answer());
        String legacy = "id,expectedRevision,title,primaryCategoryId,categoryIds,sortOrder,keywords,actions,"
                + "sourceReference,verificationNote,actionTemplate,actionRisk,tools,userDoable\n"
                + ",,旧动作记录,10,10,1,,1:2,source,verify,,,,false\n"
                + ",,旧无正文记录,10,10,1,,,source,verify,,,,false\n";
        var old = imports.importDrafts(ADMIN, Kind.FAQ, legacy.getBytes(StandardCharsets.UTF_8), false);
        assertThat(old.saved()).isEqualTo(1);
        assertThat(old.issues()).hasSize(1);
        assertThat(old.issues().get(0).row()).isEqualTo(2);
        assertThat(imports.importDrafts(ADMIN, Kind.FAQ,
                "# Knowledge\ntitle: 旧自查\nprimaryCategoryId: 10\nactions: INLINE:OBSERVE_LOCATION\n".getBytes(StandardCharsets.UTF_8),
                true).saved()).isZero();
    }

    /** 普通 FAQ 合成草稿。 */
    private DraftRequest answerDraft(String title, String answer, Integer expected, boolean approved) {
        return new DraftRequest(expected, title, "10", List.of("10"), 2, List.of("灯"), null,
                "合成来源", "合成核验", null, null, List.of(), false, approved, null, answer);
    }

    /** 发布合成数据。 */
    private AdminDetail publish(Kind kind, DraftRequest request) {
        AdminDetail draft = admin.create(ADMIN, kind, request);
        return admin.publish(ADMIN, kind, id(draft), draft.entry().revision());
    }

    /** 读取 ID。 */
    private long id(AdminDetail detail) {
        return Long.parseLong(detail.entry().id());
    }

    /** 兼容旧构造，但新正文不包含旧动作。 */
    private DraftRequest faqDraft(String title, List<ActionRef> refs, Integer expected) {
        return new DraftRequest(expected, title, "10", List.of("10"), 2, List.of("灯"), refs,
                "合成来源", "合成核验", null, null, List.of(), false, true, null, "请通过校园报修系统提交故障。");
    }
}

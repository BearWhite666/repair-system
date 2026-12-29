package edu.campus.repair.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TicketQueryModels.Detail;
import edu.campus.repair.common.dto.TicketQueryModels.Row;
import edu.campus.repair.common.dto.TicketQueryModels.Scope;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.mapper.FileAttachmentMapper;
import edu.campus.repair.mapper.InventoryMapper;
import edu.campus.repair.mapper.SlaMapper;
import edu.campus.repair.mapper.TicketAcceptanceMapper;
import edu.campus.repair.mapper.TicketChatMapper;
import edu.campus.repair.mapper.TicketQueryMapper;
import edu.campus.repair.mapper.TicketReviewMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** 仅以明确的内存 H2 和事务代理验证评价；不加载应用、消息队列、Redis 或项目运行配置。 */
class TicketReviewServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
    private static final long REVIEW_WINDOW_SECONDS = 72 * 3600L;
    private static final CurrentUser REPORTER = user(301, "REPORTER");
    private static final CurrentUser OTHER = user(302, "REPORTER");
    private static final CurrentUser ADMIN = user(101, "ADMIN");
    private static final CurrentUser WORKER = user(202, "WORKER");

    private AnnotationConfigApplicationContext context;
    private JdbcTemplate db;
    private TicketReviewService reviews;
    private ReviewFollowupService followups;
    private TicketAcceptanceService acceptance;
    private TicketQueryService queries;

    /** 创建新 H2 实例并由合成账号完成最小工单与完工日志准备。 */
    @BeforeEach
    void start() {
        context = new AnnotationConfigApplicationContext(IsolatedConfig.class);
        db = context.getBean(JdbcTemplate.class);
        reviews = context.getBean(TicketReviewService.class);
        followups = context.getBean(ReviewFollowupService.class);
        acceptance = context.getBean(TicketAcceptanceService.class);
        queries = context.getBean(TicketQueryService.class);
        db.update("""
                INSERT INTO user_account(id,username,password_hash,status) VALUES
                (101,'test-admin','unused','ACTIVE'),(201,'test-old','unused','ACTIVE'),(202,'test-worker','unused','ACTIVE'),
                (301,'test-reporter','unused','ACTIVE'),(302,'test-other','unused','ACTIVE')
                """);
        db.update("INSERT INTO `role`(id,code,name) VALUES (42,'ADMIN','Admin')");
        db.update("INSERT INTO user_role(user_id,role_id) VALUES (101,42)");
        db.update("INSERT INTO category(id,name) VALUES (10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES ('A','东','图书馆')");
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,description,priority,
                    status,source,accepted,created_at,sla_deadline,assignee_id,version,repair_completed_at,confirmation_due_at)
                VALUES (1,'ACCEPTANCE0000001',301,10,'A','图书馆','301','合成报修','NORMAL',
                    'PENDING_CONFIRM','NONE',TRUE,?,?,201,2,?,?)
                """, time(-3600), time(3600), time(-60), time(100));
        db.update("""
                INSERT INTO ticket_log(id,ticket_id,actor_id,actor_role,action,from_status,to_status,created_at)
                VALUES (11,1,201,'WORKER','REPAIR_COMPLETED','PROCESSING','PENDING_CONFIRM',?),
                    (12,1,202,'WORKER','REPAIR_COMPLETED','PROCESSING','PENDING_CONFIRM',?)
                """, time(-600), time(-60));
    }

    /** 关闭内存库并释放本测试初始化的连接。 */
    @AfterEach
    void stop() {
        if (context != null) {
            try {
                db.execute("SHUTDOWN");
            } finally {
                context.close();
            }
        }
    }

    /** 阈值、权限、重复保护和真实完工人归属不因当前受派人变化而改变。 */
    @Test
    void ratedConfirmationCreatesExactlyOneInternalFollowup() {
        assertThat(reviews.findVisible(REPORTER, 1).canReview()).isTrue();
        assertThat(followups.summary(ADMIN).averageScore()).isNull();
        for (JsonNode score : List.of(IntNode.valueOf(0), IntNode.valueOf(6), DoubleNode.valueOf(3.9), TextNode.valueOf("3"))) {
            assertThatThrownBy(() -> acceptance.confirm(REPORTER, 1, new TicketAcceptanceService.Confirmation(2,
                    new TicketReviewService.Command(score, null))))
                    .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.VALIDATION));
        }
        assertThat(state()).isEqualTo("PENDING_CONFIRM");
        assertThat(count("dispatch_event")).isZero();
        var command = new TicketAcceptanceService.Confirmation(2, rating(3));
        assertThat(acceptance.confirm(REPORTER, 1, command).status()).isEqualTo("COMPLETED");
        assertThat(ids(reporterList(Map.of("bucket", "active")))).isEmpty();
        assertThat(ids(reporterList(Map.of("bucket", "history")))).containsExactly("1");
        assertThat(reporterDetail(1).pendingReview()).isFalse();
        assertThat(reviews.findVisible(REPORTER, 1).review().repairWorkerId()).isEqualTo("202");
        assertThat(reviews.findVisible(ADMIN, 1).canReview()).isFalse();
        assertThat(count("dispatch_event")).isEqualTo(1);
        assertThat(count("review_followup")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT repair_log_id FROM ticket_review", Long.class)).isEqualTo(12L);
        assertThatThrownBy(() -> acceptance.confirm(OTHER, 1, command))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.FORBIDDEN));
        assertThatThrownBy(() -> acceptance.confirm(REPORTER, 1, command))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.DUPLICATE_REVIEW));
        assertThatThrownBy(() -> reviews.findVisible(WORKER, 1))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.FORBIDDEN));
        var row = followups.list(ADMIN, "OPEN", 1, 20).rows().get(0);
        long id = Long.parseLong(row.id());
        var close = new ReviewFollowupService.CloseCommand(IntNode.valueOf(row.version()), TextNode.valueOf("已联系确认"));
        assertThatThrownBy(() -> followups.close(REPORTER, id, close))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.FORBIDDEN));
        var noResult = new ReviewFollowupService.CloseCommand(IntNode.valueOf(row.version()), TextNode.valueOf(" "));
        assertThatThrownBy(() -> followups.close(ADMIN, id, noResult))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.VALIDATION));
        var illegalVersion = new ReviewFollowupService.CloseCommand(IntNode.valueOf(-1), TextNode.valueOf("已回访"));
        assertThatThrownBy(() -> followups.close(ADMIN, id, illegalVersion))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.VALIDATION));
        assertThat(followups.list(ADMIN, "OPEN", 1, 20).total()).isEqualTo(1);
        assertThat(followups.close(ADMIN, id, close).handledBy()).isEqualTo("101");
        assertThatThrownBy(() -> followups.close(ADMIN, id, close))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.CONFLICT));
        assertThat(followups.list(ADMIN, "CLOSED", 1, 20).total()).isEqualTo(1);
        assertThat(followups.summary(ADMIN).averageScore()).isEqualByComparingTo("3");
        assertThat(state()).isEqualTo("COMPLETED");
        assertThat(count("dispatch_event")).isEqualTo(1);
    }

    /** 1 和 2 星均需回访，临界高分为 4 星且不生成回访。 */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 4})
    void followupThresholdUsesExactScore(int score) {
        acceptance.confirm(REPORTER, 1, new TicketAcceptanceService.Confirmation(2, rating(score)));
        assertThat(reviews.findVisible(REPORTER, 1).review().score()).isEqualTo(score);
        assertThat(followups.list(ADMIN, "OPEN", 1, 20).total()).isEqualTo(score <= 3 ? 1 : 0);
    }

    /** 任何评价附带回访的持久化失败，原锁内工单状态、日志、审计、通知均回滚。 */
    @Test
    void failedFollowupRollsBackEntireConfirmation() {
        db.execute("ALTER TABLE review_followup ADD CONSTRAINT no_open_fixture CHECK (status <> 'OPEN')");
        assertThatThrownBy(() -> acceptance.confirm(REPORTER, 1,
                new TicketAcceptanceService.Confirmation(2, rating(1)))).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(state()).isEqualTo("PENDING_CONFIRM");
        assertThat(count("ticket_review")).isZero();
        assertThat(count("review_followup")).isZero();
        assertThat(count("audit_log")).isZero();
        assertThat(count("dispatch_event")).isZero();
        assertThat(count("ticket_log")).isEqualTo(2);
    }

    /** 自动确认不生成评价，完成后并发补评只允许一次且不重写确认数据。 */
    @Test
    void automaticCompletionCanBeRatedLaterOnce() throws Exception {
        db.update("UPDATE ticket SET repair_completed_at=?,confirmation_due_at=? WHERE id=1", time(-1300000), time(-4000));
        db.update("UPDATE ticket SET created_at=? WHERE id=1", time(-2000000));
        db.update("UPDATE ticket_log SET created_at=? WHERE id=12", time(-1300000));
        assertThat(acceptance.confirmExpired()).isEqualTo(1);
        assertThat(ids(reporterList(Map.of("bucket", "active", "status", "PENDING_REVIEW")))).containsExactly("1");
        assertThat(reporterDetail(1).confirmedAt()).isEqualTo(NOW);
        assertThat(count("ticket_review")).isZero();
        assertThat(count("dispatch_event")).isEqualTo(2);
        var gate = new CountDownLatch(1);
        var execution = Executors.newFixedThreadPool(2);
        try {
            var first = execution.submit(() -> submitAtGate(gate));
            var second = execution.submit(() -> submitAtGate(gate));
            gate.countDown();
            assertThat(List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(BizCode.SUCCESS, BizCode.DUPLICATE_REVIEW);
        } finally {
            execution.shutdownNow();
        }
        assertThat(db.queryForObject("SELECT confirmation_method FROM ticket WHERE id=1", String.class)).isEqualTo("AUTO");
        assertThat(db.queryForObject("SELECT version FROM ticket WHERE id=1", Integer.class)).isEqualTo(3);
        assertThat(count("dispatch_event")).isEqualTo(2);
        assertThat(count("review_followup")).isZero();
        assertThat(followups.summary(ADMIN).distribution().get(5)).isEqualTo(1L);
        assertThat(ids(reporterList(Map.of("bucket", "active")))).isEmpty();
        assertThat(ids(reporterList(Map.of("bucket", "history")))).containsExactly("1");
    }

    /** 历史证据有同一时刻多个完工记录时，可不评分确认，不猜最后负责人。 */
    @Test
    void missingUnambiguousCompletionDoesNotPreventUnratedConfirmation() {
        db.update("UPDATE ticket_log SET created_at=? WHERE id=11", time(-60));
        assertThat(reviews.findVisible(REPORTER, 1).canReview()).isFalse();
        acceptance.confirm(REPORTER, 1, new TicketAcceptanceService.Confirmation(2, null));
        assertThat(state()).isEqualTo("COMPLETED");
        assertThat(ids(reporterList(Map.of("bucket", "history")))).containsExactly("1");
        assertThat(reporterDetail(1).pendingReview()).isFalse();
        assertThatThrownBy(() -> reviews.submitAfterCompletion(REPORTER, 1, rating(4)))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.reason()).isEqualTo("COMPLETION_UNKNOWN"));
    }

    /** 并发测试只抓取可预期的业务结果；数据库或锁异常不会被吞掉。 */
    private BizCode submitAtGate(CountDownLatch gate) throws InterruptedException {
        gate.await();
        try {
            reviews.submitAfterCompletion(REPORTER, 1, rating(5));
            return BizCode.SUCCESS;
        } catch (BizException ex) {
            return ex.code();
        }
    }

    /** 手动确认后未评工单留在报修人当前页，真实评价成功立即归档。 */
    @Test
    void manualConfirmationMovesToReporterHistoryOnlyAfterRating() {
        assertThat(reporterDetail(1).pendingReview()).isFalse();
        acceptance.confirm(REPORTER, 1, new TicketAcceptanceService.Confirmation(2, null));
        var active = reporterList(Map.of("bucket", "active"));
        assertThat(ids(active)).containsExactly("1");
        var row = (Row) active.items().get(0);
        assertThat(row.status()).isEqualTo("COMPLETED");
        assertThat(row.pendingReview()).isTrue();
        assertThat(row.confirmedAt()).isEqualTo(NOW);
        assertThat(reporterDetail(1).pendingReview()).isTrue();
        assertThat(ids(reporterList(Map.of("bucket", "history")))).isEmpty();

        var workerScope = queries.workerScope(user(201, "WORKER"));
        assertThat(ids(list(workerScope, Map.of("bucket", "active")))).isEmpty();
        assertThat(ids(list(workerScope, Map.of("bucket", "history")))).containsExactly("1");
        assertThat(((Row) list(workerScope, Map.of("bucket", "history")).items().get(0)).pendingReview()).isNull();
        assertThat(((Detail) queries.readWorkerTarget(user(201, "WORKER"), "1")).row().pendingReview()).isNull();
        assertThat(queries.managementDetail(ADMIN, "1").ticket().row().pendingReview()).isNull();
        assertThat(((PageResult<?>) queries.managementList(ADMIN, Map.of("bucket", "active")).get("result"))
                .total()).isZero();
        assertThat(((PageResult<?>) queries.managementList(ADMIN, Map.of("bucket", "history")).get("result"))
                .total()).isEqualTo(1);
        assertThatThrownBy(() -> list(workerScope, Map.of("status", "PENDING_REVIEW")))
                .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.code()).isEqualTo(BizCode.VALIDATION));

        reviews.submitAfterCompletion(REPORTER, 1, rating(4));
        assertThat(ids(reporterList(Map.of("bucket", "active", "status", "PENDING_REVIEW")))).isEmpty();
        assertThat(ids(reporterList(Map.of("bucket", "history")))).containsExactly("1");
        assertThat(reporterDetail(1).pendingReview()).isFalse();
        assertThat(state()).isEqualTo("COMPLETED");
    }

    /** 匹配截止边界、分页和总数，超期进历史后仍可真实补评。 */
    @Test
    void reportBucketsSplitAtExactlySeventyTwoHoursBeforePagination() {
        Instant cutoff = NOW.minusSeconds(REVIEW_WINDOW_SECONDS);
        historyFixture(2, 301, "COMPLETED", cutoff, true);
        historyFixture(3, 301, "COMPLETED", cutoff.minusMillis(1), true);
        historyFixture(4, 301, "COMPLETED", NOW, false);
        historyFixture(5, 301, "COMPLETED", cutoff.plusMillis(1), true);
        historyFixture(6, 301, "COMPLETED", NOW, true);
        historyFixture(7, 301, "CANCELLED", NOW, false);
        historyFixture(8, 301, "REJECTED", NOW, false);
        historyFixture(9, 302, "COMPLETED", NOW, true);
        historyFixture(10, 301, "COMPLETED", null, false);

        var first = reporterList(Map.of("bucket", "active", "status", "PENDING_REVIEW", "page", "1", "size", "1"));
        var second = reporterList(Map.of("bucket", "active", "status", "PENDING_REVIEW", "page", "2", "size", "1"));
        var third = reporterList(Map.of("bucket", "active", "status", "PENDING_REVIEW", "page", "3", "size", "1"));
        assertThat(first.total()).isEqualTo(2);
        assertThat(second.total()).isEqualTo(2);
        assertThat(third.total()).isEqualTo(2);
        assertThat(ids(first)).containsExactly("6");
        assertThat(ids(second)).containsExactly("5");
        assertThat(ids(third)).isEmpty();
        assertThat(ids(reporterList(Map.of("status", "PENDING_REVIEW")))).containsExactly("6", "5");
        assertThat(reporterList(Map.of("bucket", "history", "status", "PENDING_REVIEW")).total()).isZero();
        assertThat(ids(reporterList(Map.of("bucket", "active")))).containsExactly("1", "6", "5");
        var history = reporterList(Map.of("bucket", "history"));
        assertThat(history.total()).isEqualTo(6);
        assertThat(ids(history)).containsExactly("10", "8", "7", "4", "3", "2");
        assertThat(history.items().stream().map(Row.class::cast)).allMatch(row -> Boolean.FALSE.equals(row.pendingReview()));
        assertThat(reporterDetail(5).pendingReview()).isTrue();
        assertThat(reporterDetail(2).pendingReview()).isFalse();
        assertThat(reporterDetail(3).pendingReview()).isFalse();
        assertThat(reporterDetail(4).pendingReview()).isFalse();
        assertThat(reviews.findVisible(REPORTER, 2).canReview()).isTrue();
        assertThat(reviews.findVisible(REPORTER, 4).canReview()).isFalse();

        assertThat(reviews.submitAfterCompletion(REPORTER, 2, rating(5)).score()).isEqualTo(5);
        assertThat(ids(reporterList(Map.of("bucket", "history")))).containsExactlyElementsOf(ids(history));
        assertThat(reporterDetail(2).pendingReview()).isFalse();
    }

    /** 合成原始工单，可选写入能够核实的完工记录。 */
    private void historyFixture(long id, long reporter, String status, Instant confirmedAt, boolean trusted) {
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,description,priority,
                    status,source,accepted,created_at,sla_deadline,assignee_id,version,repair_completed_at,completed_at)
                VALUES (?,?,?,10,'A','Test','301','Fixture','NORMAL',?,'NONE',TRUE,?,?,202,3,?,?)
                """, id, String.format("TESTREVIEW%07d", id), reporter, status, time(-1000000 + id), time(3600),
                time(-900000), confirmedAt == null ? null : Timestamp.from(confirmedAt));
        if (trusted) {
            db.update("""
                    INSERT INTO ticket_log(id,ticket_id,actor_id,actor_role,action,from_status,to_status,created_at)
                    VALUES (?, ?, 202, 'WORKER', 'REPAIR_COMPLETED', 'PROCESSING', 'PENDING_CONFIRM', ?)
                    """, 100 + id, id, time(-900000));
        }
    }

    /** 通过原报修人权限查询实际 MyBatis 分页。 */
    private PageResult<?> reporterList(Map<String, String> query) {
        return list(queries.scope(REPORTER, "mine"), query);
    }

    /** 用元数据保留列表的实际分页总数。 */
    private PageResult<?> list(Scope scope, Map<String, String> query) {
        return (PageResult<?>) queries.list(scope, query).get("result");
    }

    /** 经实际详情路径读取报修人投影。 */
    private Row reporterDetail(long id) {
        return ((Detail) queries.read(queries.scope(REPORTER, "mine"), Long.toString(id), false)).row();
    }

    /** 按分页顺序提取工单 ID。 */
    private static List<String> ids(PageResult<?> page) {
        return page.items().stream().map(Row.class::cast).map(Row::id).toList();
    }

    /** 查询合成工单当前状态。 */
    private String state() {
        return db.queryForObject("SELECT status FROM ticket WHERE id=1", String.class);
    }

    /** 统计测试自身固定表名。 */
    private long count(String table) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    /** 报修人合成评分。 */
    private static TicketReviewService.Command rating(int score) {
        return new TicketReviewService.Command(IntNode.valueOf(score), TextNode.valueOf("合成回访样本"));
    }

    /** 以固定时钟构造毫秒精度的时间戳。 */
    private static Timestamp time(long offsetSeconds) {
        return Timestamp.from(NOW.plusSeconds(offsetSeconds));
    }

    /** 构建不依赖项目账户服务的合成登录用户。 */
    private static CurrentUser user(long id, String role) {
        return new CurrentUser(id, "test-" + id, "fixture", List.of(role), List.of(), false);
    }

    /** 只接入本路径使用的 Bean，明确不存在真实 MQ、Redis、HTTP 或磁盘附件配置。 */
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class IsolatedConfig {
        /** 生成独一无二的内存库，并显式限定 H2 JDBC 驱动。 */
        @Bean
        DriverManagerDataSource dataSource() {
            var url = "jdbc:h2:mem:rating_" + java.util.UUID.randomUUID()
                    + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE;DB_CLOSE_DELAY=-1";
            var source = new DriverManagerDataSource(url, "sa", "");
            source.setDriverClassName("org.h2.Driver");
            new ResourceDatabasePopulator(new ClassPathResource("schema-test.sql")).execute(source);
            return source;
        }

        /** 从唯一合成数据源创建访问器。 */
        @Bean
        JdbcTemplate jdbc(DriverManagerDataSource source) {
            return new JdbcTemplate(source);
        }

        /** 使用普通 JDBC 事务绑定工单锁和评价写入。 */
        @Bean
        PlatformTransactionManager transactionManager(DriverManagerDataSource source) {
            return new JdbcTransactionManager(source);
        }

        /** 验收 Mapper 使用内存库。 */
        @Bean
        TicketAcceptanceMapper acceptanceMapper(JdbcTemplate jdbc) {
            return new TicketAcceptanceMapper(jdbc);
        }

        /** 评价与回访 Mapper 使用相同的合成事务数据源。 */
        @Bean
        TicketReviewMapper reviewMapper(JdbcTemplate jdbc, TicketQueryMapper queries) {
            return new TicketReviewMapper(jdbc, queries);
        }

        /** 只为该功能装载真实 MyBatis SQL，但唯一数据源仍是 H2。 */
        @Bean
        SqlSessionTemplate querySession(DriverManagerDataSource source) throws Exception {
            var factory = new SqlSessionFactoryBean();
            factory.setDataSource(source);
            var configuration = new org.apache.ibatis.session.Configuration();
            configuration.setMapUnderscoreToCamelCase(true);
            factory.setConfiguration(configuration);
            factory.setMapperLocations(new ClassPathResource("mapper/TicketQueryMapper.xml"));
            return new SqlSessionTemplate(factory.getObject());
        }

        /** 使用正式列表、详情和完工核验 Mapper。 */
        @Bean
        TicketQueryMapper queryMapper(SqlSessionTemplate session) {
            return session.getMapper(TicketQueryMapper.class);
        }

        /** 将正式查询服务连到 H2，非本功能的聊天和附件做替身。 */
        @Bean
        TicketQueryService queries(TicketQueryMapper mapper, Environment environment, DispatchRepository dispatch,
                JdbcTemplate jdbc) {
            return new TicketQueryService(mapper, mock(TicketChatMapper.class), mock(FileAttachmentMapper.class),
                    environment, Clock.fixed(NOW, ZoneOffset.UTC), dispatch, new SlaMapper(jdbc),
                    new CompletionInventoryService(new InventoryMapper(jdbc)));
        }

        /** 管理员权限判定也只查询内存库中的合成角色。 */
        @Bean
        DispatchRepository dispatch(JdbcTemplate jdbc) {
            return new DispatchRepository(JdbcClient.create(jdbc));
        }

        /** 注册评价服务并启用事务代理。 */
        @Bean
        TicketReviewService reviews(TicketReviewMapper mapper, TicketAcceptanceMapper acceptance, DispatchRepository dispatch) {
            return new TicketReviewService(mapper, acceptance, dispatch, Clock.fixed(NOW, ZoneOffset.UTC));
        }

        /** 注册回访服务并启用事务代理。 */
        @Bean
        ReviewFollowupService followups(TicketReviewMapper mapper, DispatchRepository dispatch) {
            return new ReviewFollowupService(mapper, dispatch, Clock.fixed(NOW, ZoneOffset.UTC));
        }

        /** 不接触实际附件存储；验收相关回滚覆盖真实事务内的写入。 */
        @Bean
        TicketAcceptanceService acceptance(TicketAcceptanceMapper mapper, TicketReviewService reviews, PlatformTransactionManager tx) {
            return new TicketAcceptanceService(mapper, mock(FileAttachmentMapper.class), mock(FileStorageService.class),
                    Clock.fixed(NOW, ZoneOffset.UTC), new TransactionTemplate(tx), reviews);
        }
    }
}

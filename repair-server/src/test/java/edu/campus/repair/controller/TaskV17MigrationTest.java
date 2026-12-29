package edu.campus.repair.controller;

import edu.campus.repair.common.dto.TicketQueryModels.Filter;
import edu.campus.repair.common.dto.TicketQueryModels.Scope;
import edu.campus.repair.mapper.TicketQueryMapper;
import edu.campus.repair.support.PipelineTestEnvironment;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 在真实 MySQL 上复查 V16 存量记录及 V17 待审批唯一性。 */
@Tag("mysql")
class TaskV17MigrationTest {
    /** 只增调度申请表，保留历史迁移和合成业务记录，重复迁移为空操作。 */
    @Test
    void upgradesV16ExactlyOnceAndPreservesExistingRows() throws Exception {
        var database = PipelineTestEnvironment.database("tp_task_migration");
        var source = new DriverManagerDataSource(database.url(), database.user(), database.password());
        var before = Flyway.configure().dataSource(source).target("16").load();
        assertThat(before.migrate().migrationsExecuted).isEqualTo(16);

        var jdbc = new JdbcTemplate(source);
        seedV16(jdbc);
        var previousTables = tables(jdbc);
        var previousColumns = columns(jdbc);
        var previousHistory = jdbc.queryForList("SELECT * FROM flyway_schema_history ORDER BY installed_rank");
        var previousAccounts = jdbc.queryForList("SELECT * FROM user_account ORDER BY id");
        var previousTickets = jdbc.queryForList("SELECT * FROM ticket ORDER BY id");
        var previousNotifications = jdbc.queryForList("SELECT * FROM notification ORDER BY id");

        var latest = Flyway.configure().dataSource(source).target("17").load();
        assertThat(latest.migrate().migrationsExecuted).isOne();
        assertThat(latest.info().current().getVersion().getVersion()).isEqualTo("17");
        assertThat(latest.migrate().migrationsExecuted).isZero();
        var expectedTables = new HashSet<>(previousTables);
        assertThat(expectedTables.add("task_request")).isTrue();
        assertThat(tables(jdbc)).containsExactlyInAnyOrderElementsOf(expectedTables);
        assertThat(columns(jdbc).stream().filter(column -> !column.get("TABLE_NAME").equals("task_request")))
                .containsExactlyElementsOf(previousColumns);
        var history = jdbc.queryForList("SELECT * FROM flyway_schema_history ORDER BY installed_rank");
        assertThat(history).hasSize(previousHistory.size() + 1);
        assertThat(history.subList(0, previousHistory.size())).isEqualTo(previousHistory);
        assertThat(jdbc.queryForList("SELECT * FROM user_account ORDER BY id")).isEqualTo(previousAccounts);
        assertThat(jdbc.queryForList("SELECT * FROM ticket ORDER BY id")).isEqualTo(previousTickets);
        assertThat(jdbc.queryForList("SELECT * FROM notification ORDER BY id")).isEqualTo(previousNotifications);

        assertThat(addPendingRequest(jdbc)).isOne();
        assertThatThrownBy(() -> addPendingRequest(jdbc)).isInstanceOf(DuplicateKeyException.class);
        jdbc.update("UPDATE task_request SET status='REJECTED' WHERE ticket_id=61");
        assertThat(addPendingRequest(jdbc)).isOne();
        assertThat(jdbc.queryForList("SELECT status FROM task_request ORDER BY id", String.class))
                .containsExactly("REJECTED", "PENDING_APPROVAL");
        verifyV18Migration(source, jdbc);
    }

    /** 在同一个 CI 隔离库继续升级 V18，保留 V17 验收后的真实结构和测试数据。 */
    private static void verifyV18Migration(DriverManagerDataSource source, JdbcTemplate jdbc) throws Exception {
        jdbc.update("""
                INSERT INTO ticket_log(id,ticket_id,actor_id,actor_role,action,from_status,to_status,created_at)
                VALUES (71,61,602,'WORKER','REPAIR_COMPLETED','ASSIGNED','PENDING_CONFIRM','2026-01-02')
                """);
        jdbc.update("""
                UPDATE ticket SET status='COMPLETED',repair_completed_at='2026-01-02',
                    completed_at='2026-01-03',confirmation_method='MANUAL' WHERE id=61
                """);
        var previousTables = tables(jdbc);
        var previousColumns = columns(jdbc);
        var previousHistory = jdbc.queryForList("SELECT * FROM flyway_schema_history ORDER BY installed_rank");
        var previousRows = new java.util.LinkedHashMap<String, List<Map<String, Object>>>();
        for (String table : List.of("user_account", "ticket", "ticket_log", "notification", "task_request")) {
            previousRows.put(table, jdbc.queryForList("SELECT * FROM " + table + " ORDER BY id"));
        }

        var reviewMigration = Flyway.configure().dataSource(source).target("18").load();
        assertThat(reviewMigration.migrate().migrationsExecuted).isOne();
        assertThat(reviewMigration.info().current().getVersion().getVersion()).isEqualTo("18");
        assertThat(reviewMigration.migrate().migrationsExecuted).isZero();
        var expectedTables = new HashSet<>(previousTables);
        assertThat(expectedTables.add("ticket_review")).isTrue();
        assertThat(expectedTables.add("review_followup")).isTrue();
        assertThat(tables(jdbc)).containsExactlyInAnyOrderElementsOf(expectedTables);
        assertThat(columns(jdbc).stream().filter(column -> !List.of("ticket_review", "review_followup")
                .contains(column.get("TABLE_NAME")))).containsExactlyElementsOf(previousColumns);
        var history = jdbc.queryForList("SELECT * FROM flyway_schema_history ORDER BY installed_rank");
        assertThat(history).hasSize(previousHistory.size() + 1);
        assertThat(history.subList(0, previousHistory.size())).isEqualTo(previousHistory);
        previousRows.forEach((table, rows) ->
                assertThat(jdbc.queryForList("SELECT * FROM " + table + " ORDER BY id")).isEqualTo(rows));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ticket_review", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM review_followup", Integer.class)).isZero();

        assertPendingReviewProjection(source, true);
        assertThatThrownBy(() -> insertReview(jdbc, 81, 0)).isInstanceOf(DataAccessException.class);
        assertThat(insertReview(jdbc, 81, 3)).isOne();
        assertThatThrownBy(() -> insertReview(jdbc, 82, 5)).isInstanceOf(DuplicateKeyException.class);
        assertThat(jdbc.update("""
                INSERT INTO review_followup(review_id,status,created_at)
                VALUES (81,'OPEN','2026-01-03')
                """)).isOne();
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO review_followup(review_id,status,created_at)
                VALUES (81,'OPEN','2026-01-03')
                """)).isInstanceOf(DuplicateKeyException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ticket_review", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM review_followup", Integer.class)).isOne();
        assertPendingReviewProjection(source, false);
        previousRows.forEach((table, rows) ->
                assertThat(jdbc.queryForList("SELECT * FROM " + table + " ORDER BY id")).isEqualTo(rows));
    }

    /** 校验 V18 在 CI MySQL 上的实际 Mapper 待评价、分页、详情和历史投影。 */
    private static void assertPendingReviewProjection(DriverManagerDataSource source, boolean pending) throws Exception {
        var factory = new SqlSessionFactoryBean();
        factory.setDataSource(source);
        var configuration = new org.apache.ibatis.session.Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/TicketQueryMapper.xml"));
        try (var session = factory.getObject().openSession()) {
            var mapper = session.getMapper(TicketQueryMapper.class);
            var scope = new Scope(601, false, true, false, true, Instant.parse("2026-01-01T00:00:00Z"));
            var review = new Filter(1, 10, 0, "PENDING_REVIEW", null, null, null, "active");
            var history = new Filter(1, 10, 0, null, null, null, null, "history");
            assertThat(mapper.count(scope, review)).isEqualTo(pending ? 1 : 0);
            assertThat(mapper.rows(scope, review)).hasSize(pending ? 1 : 0);
            assertThat(mapper.count(scope, history)).isEqualTo(pending ? 0 : 1);
            assertThat(mapper.rows(scope, history)).hasSize(pending ? 0 : 1);
            var detail = mapper.detail(scope, 61);
            assertThat(detail.status()).isEqualTo("COMPLETED");
            assertThat(detail.pendingReview()).isEqualTo(pending);
            assertThat(mapper.reviewCompletion(61).logId()).isEqualTo(71L);
        }
    }

    /** 在隔离库测试评价的外键、分值和工单唯一约束。 */
    private static int insertReview(JdbcTemplate jdbc, long id, int score) {
        return jdbc.update("""
                INSERT INTO ticket_review(id,ticket_id,reporter_id,repair_worker_id,repair_log_id,score,created_at)
                VALUES (?,61,601,602,71,?,'2026-01-03')
                """, id, score);
    }

    /** 仅在 V16 结构中插入合成账号、工单与通知。 */
    private static void seedV16(JdbcTemplate jdbc) {
        jdbc.update("""
                INSERT INTO user_account(id,username,password_hash)
                VALUES(601,'migration-reporter','unused'),(602,'migration-worker','unused')
                """);
        jdbc.update("""
                INSERT INTO user_building_option(building_code,campus_name,building_name)
                VALUES('V16','测试校区','测试楼')
                """);
        jdbc.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,description,
                                   priority,status,source,accepted,created_at,sla_deadline,assignee_id)
                SELECT 61,'MIGRATION61',601,MIN(id),'V16','测试楼','101','隔离迁移工单',
                       'NORMAL','ASSIGNED','NONE',FALSE,'2026-01-01','2026-01-02',602
                FROM category
                """);
        jdbc.update("""
                INSERT INTO notification(receiver_user_id,ticket_id,event_key,event_type,created_at,created_seq)
                VALUES(602,61,'migration-fixture','DISPATCH_ASSIGNED','2026-01-01',1)
                """);
    }

    /** 按名称读取本库表集合，与环境无关。 */
    private static List<String> tables(JdbcTemplate jdbc) {
        return jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE()
                ORDER BY table_name
                """, String.class);
    }

    /** 读取旧表的列结构，包括顺序、类型、默认值和生成表达式。 */
    private static List<Map<String, Object>> columns(JdbcTemplate jdbc) {
        return jdbc.queryForList("""
                SELECT TABLE_NAME, COLUMN_NAME, ORDINAL_POSITION, COLUMN_TYPE, COLUMN_DEFAULT, IS_NULLABLE,
                       CHARACTER_SET_NAME, COLLATION_NAME, COLUMN_KEY, EXTRA, GENERATION_EXPRESSION
                FROM information_schema.columns WHERE table_schema=DATABASE()
                ORDER BY TABLE_NAME, ORDINAL_POSITION
                """);
    }

    /** 申请同一工单，验证约束由数据库真正执行。 */
    private static int addPendingRequest(JdbcTemplate jdbc) {
        return jdbc.update("""
                INSERT INTO task_request(ticket_id,requester_id,target_id,ticket_version,request_type,status,reason,created_at)
                VALUES(61,602,601,0,'TRANSFER','PENDING_APPROVAL','合成申请','2026-01-01')
                """);
    }
}

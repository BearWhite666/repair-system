package edu.campus.repair.controller;

import edu.campus.repair.support.PipelineTestEnvironment;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
    void upgradesV16ExactlyOnceAndPreservesExistingRows() {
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

        var latest = Flyway.configure().dataSource(source).load();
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

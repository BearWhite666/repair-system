package edu.campus.repair.controller;

import edu.campus.repair.common.dto.TicketQueryModels.Filter;
import edu.campus.repair.common.dto.TicketQueryModels.Scope;
import edu.campus.repair.mapper.InventoryMapper;
import edu.campus.repair.mapper.SlaMapper;
import java.sql.Timestamp;
import edu.campus.repair.mapper.TicketQueryMapper;
import edu.campus.repair.support.PipelineTestEnvironment;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 在真实 MySQL 上独立复查 V16 至 V21 各次迁移及存量数据。 */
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
        verifyV19Migration(source, jdbc);
        verifyV20Migration(source, jdbc);
        verifyV21Migration(source, jdbc);
        verifyKnowledgeMigration(source, jdbc);
    }

    /** V22 旧引用与 V23 内联步骤共存；不变更历史业务行。 */
    private static void verifyKnowledgeMigration(DriverManagerDataSource source, JdbcTemplate jdbc) {
        var before = Flyway.configure().dataSource(source).target("22").load();
        assertThat(before.migrate().migrationsExecuted).isOne();
        jdbc.update("""
                INSERT INTO kb_entry(id,kind,lifecycle,revision,latest_version,active_version,primary_category_id,
                    normalized_name,created_at,updated_at)
                SELECT 8001,'ACTION','PUBLISHED',1,1,1,MIN(id),'legacy action','2026-01-03','2026-01-03' FROM category
                """);
        jdbc.update("""
                INSERT INTO kb_entry(id,kind,lifecycle,revision,latest_version,active_version,primary_category_id,
                    normalized_name,created_at,updated_at)
                SELECT 8002,'FAQ','PUBLISHED',1,1,1,MIN(id),'legacy faq','2026-01-03','2026-01-03' FROM category
                """);
        jdbc.update("""
                INSERT INTO kb_entry_version(entry_id,version,title,normalized_title,primary_category_id,
                    source_reference,verification_note,author_id,created_at,published_at,approved)
                SELECT id,1,normalized_name,normalized_name,primary_category_id,'fixture','fixture',601,
                    '2026-01-03','2026-01-03',1 FROM kb_entry WHERE id IN (8001,8002)
                """);
        jdbc.update("INSERT INTO kb_version_action(entry_id,version,step_order,action_id,action_version) VALUES(8002,1,1,8001,1)");
        String legacyProjection = "SELECT entry_id,version,step_order,action_id,action_version FROM kb_version_action ORDER BY step_order";
        var previous = jdbc.queryForList(legacyProjection);
        var oldEntries = jdbc.queryForList("SELECT * FROM kb_entry ORDER BY id");
        var oldVersions = jdbc.queryForList("SELECT * FROM kb_entry_version ORDER BY entry_id,version");
        var after = Flyway.configure().dataSource(source).target("23").load();
        assertThat(after.migrate().migrationsExecuted).isOne();
        assertThat(after.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForList(legacyProjection)).isEqualTo(previous);
        assertThat(jdbc.queryForList("SELECT * FROM kb_entry ORDER BY id")).isEqualTo(oldEntries);
        assertThat(jdbc.queryForList("SELECT * FROM kb_entry_version ORDER BY entry_id,version")).isEqualTo(oldVersions);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.referential_constraints
                WHERE constraint_schema=DATABASE() AND table_name='kb_version_action'
                """, Integer.class)).isEqualTo(2);
        String insert = "INSERT INTO kb_version_action(entry_id,version,step_order,action_id,action_version,inline_template)"
                + " VALUES(8002,1,2,?,?,?)";
        assertThatThrownBy(() -> jdbc.update(insert, null, null, null)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(insert, 8001, null, null)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(insert, 8001, 1, "OBSERVE_LOCATION")).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(insert, null, null, "unknown")).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(insert, null, null, "observe_location")).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(insert, 999999, 1, null)).isInstanceOf(DataAccessException.class);
        assertThat(jdbc.update(insert, null, null, "OBSERVE_LOCATION")).isOne();
        assertThat(jdbc.queryForList("SELECT inline_template FROM kb_version_action ORDER BY step_order", String.class))
                .containsExactly(null, "OBSERVE_LOCATION");
        var beforeV24 = jdbc.queryForList("SELECT * FROM kb_entry_version ORDER BY entry_id,version");
        var beforeSteps = jdbc.queryForList("SELECT * FROM kb_version_action ORDER BY entry_id,version,step_order");
        var v24 = Flyway.configure().dataSource(source).target("24").load();
        assertThat(v24.migrate().migrationsExecuted).isOne();
        assertThat(v24.migrate().migrationsExecuted).isZero();
        var restoredRows = jdbc.queryForList("SELECT * FROM kb_entry_version ORDER BY entry_id,version");
        assertThat(restoredRows).allSatisfy(row -> assertThat(row.remove("answer_text")).isNull());
        assertThat(restoredRows).isEqualTo(beforeV24);
        assertThat(jdbc.queryForList("SELECT * FROM kb_version_action ORDER BY entry_id,version,step_order"))
                .isEqualTo(beforeSteps);
        assertThat(jdbc.update("UPDATE kb_entry_version SET answer_text=? WHERE entry_id=8002 AND version=1",
                "重新连接校园网。\n必要时直接报修。")).isOne();
        assertThat(jdbc.queryForObject("SELECT answer_text FROM kb_entry_version WHERE entry_id=8002 AND version=1",
                String.class)).isEqualTo("重新连接校园网。\n必要时直接报修。");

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

    /** 验证 V19 仅新增 SLA 台账、关闭策略和索引，并保留 V18 的评价、通知与险情。 */
    private static void verifyV19Migration(DriverManagerDataSource source, JdbcTemplate jdbc) throws Exception {
        var previousTables = new HashSet<>(tables(jdbc));
        var previousColumns = slaComparableColumns(jdbc);
        var previousIndexes = indexes(jdbc);
        var previousHistory = jdbc.queryForList("SELECT * FROM flyway_schema_history ORDER BY installed_rank");
        var previousRows = new java.util.LinkedHashMap<String, List<Map<String, Object>>>();
        for (String table : List.of("user_account", "ticket", "ticket_log", "notification", "task_request",
                "ticket_review", "review_followup", "emergency_case", "dispatch_record", "dispatch_event")) {
            previousRows.put(table, migrationRows(jdbc, table));
        }

        var slaMigration = Flyway.configure().dataSource(source).target("19").load();
        assertThat(slaMigration.migrate().migrationsExecuted).isOne();
        assertThat(slaMigration.info().current().getVersion().getVersion()).isEqualTo("19");
        assertThat(slaMigration.migrate().migrationsExecuted).isZero();
        var newTables = List.of("ticket_sla_policy", "ticket_sla_escalation");
        assertThat(previousTables.addAll(newTables)).isTrue();
        assertThat(tables(jdbc)).containsExactlyInAnyOrderElementsOf(previousTables);
        assertThat(slaComparableColumns(jdbc).stream().filter(column -> !newTables.contains(column.get("TABLE_NAME"))))
                .containsExactlyElementsOf(previousColumns);
        var history = jdbc.queryForList("SELECT * FROM flyway_schema_history ORDER BY installed_rank");
        assertThat(history).hasSize(previousHistory.size() + 1);
        assertThat(history.subList(0, previousHistory.size())).isEqualTo(previousHistory);
        previousRows.forEach((table, rows) ->
                assertThat(migrationRows(jdbc, table)).isEqualTo(rows));
        assertPendingReviewProjection(source, false);

        var sla = new SlaMapper(jdbc);
        assertThat(sla.policy(false)).isEqualTo(new SlaMapper.Policy(false, null, 0));
        assertThat(sla.summary(61)).isNull();
        assertThat(sla.due(Instant.parse("2026-01-04T00:00:00Z"), null, 10)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ticket_sla_policy", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ticket_sla_escalation", Integer.class)).isZero();
        assertThatThrownBy(() -> jdbc.update("INSERT INTO ticket_sla_policy(id) VALUES (2)"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE ticket_sla_policy SET auto_reassign=TRUE WHERE id=1"))
                .isInstanceOf(DataAccessException.class);
        var nextIndexes = indexes(jdbc);
        assertThat(nextIndexes.stream().filter(index -> !newTables.contains(index.get("TABLE_NAME"))
                && !("ticket".equals(index.get("TABLE_NAME")) && "idx_ticket_sla_due".equals(index.get("INDEX_NAME")))))
                .containsExactlyElementsOf(previousIndexes);
        assertThat(indexColumns(jdbc, "ticket", "idx_ticket_sla_due"))
                .containsExactly("overdue", "sla_deadline", "id", "status");
        assertThat(indexColumns(jdbc, "ticket_sla_escalation", "idx_sla_pending"))
                .containsExactly("decision", "ticket_id");
    }

    /** V20 单步添加空库存和流水，保持 V19 及以前的历史、结构和业务事实。 */
    private static void verifyV20Migration(DriverManagerDataSource source, JdbcTemplate jdbc) throws Exception {
        assertThat(jdbc.update("""
                INSERT INTO ticket_sla_escalation(ticket_id,deadline,detected_at,observed_status,observed_owner_id,
                    observed_version,policy_version,decision,reason_code,decided_at)
                VALUES (61,'2026-01-02','2026-01-02','ASSIGNED',602,0,0,'SKIPPED','POLICY_DISABLED','2026-01-02')
                """)).isOne();
        var beforeTables = new HashSet<>(tables(jdbc));
        var beforeColumns = columns(jdbc);
        var beforeIndexes = indexes(jdbc);
        var historySql = "SELECT * FROM flyway_schema_history ORDER BY installed_rank";
        var beforeHistory = jdbc.queryForList(historySql);
        var beforeRows = new java.util.LinkedHashMap<String, List<Map<String, Object>>>();
        for (String table : List.of("user_account", "ticket", "ticket_log", "notification", "task_request",
                "ticket_review", "review_followup", "emergency_case", "dispatch_record", "dispatch_event",
                "ticket_sla_policy", "ticket_sla_escalation")) {
            beforeRows.put(table, migrationRows(jdbc, table));
        }

        var next = Flyway.configure().dataSource(source).target("20").load();
        assertThat(next.migrate().migrationsExecuted).isOne();
        assertThat(next.info().current().getVersion().getVersion()).isEqualTo("20");
        assertThat(next.migrate().migrationsExecuted).isZero();
        var newTables = List.of("inventory_item", "inventory_movement");
        assertThat(beforeTables.addAll(newTables)).isTrue();
        assertThat(tables(jdbc)).containsExactlyInAnyOrderElementsOf(beforeTables);
        assertThat(columns(jdbc).stream().filter(col -> !newTables.contains(col.get("TABLE_NAME"))))
                .containsExactlyElementsOf(beforeColumns);
        assertThat(indexes(jdbc).stream().filter(index -> !newTables.contains(index.get("TABLE_NAME"))))
                .containsExactlyElementsOf(beforeIndexes);
        var history = jdbc.queryForList(historySql);
        assertThat(history).hasSize(beforeHistory.size() + 1);
        assertThat(history.subList(0, beforeHistory.size())).isEqualTo(beforeHistory);
        beforeRows.forEach((table, rows) -> assertThat(migrationRows(jdbc, table)).isEqualTo(rows));
        assertPendingReviewProjection(source, false);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory_item", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory_movement", Integer.class)).isZero();
        assertThat(indexColumns(jdbc, "inventory_item", "idx_inventory_enabled_name"))
                .containsExactly("enabled", "name", "id");
        assertThat(indexColumns(jdbc, "inventory_movement", "idx_inventory_movement_ticket"))
                .containsExactly("ticket_id", "completion_log_id");
        assertThat(indexColumns(jdbc, "inventory_movement", "idx_inventory_movement_item_time"))
                .containsExactly("item_id", "happened_at", "id");
        assertThat(indexColumns(jdbc, "inventory_movement", "idx_inventory_movement_time"))
                .containsExactly("happened_at", "id");
        assertThat(indexColumns(jdbc, "inventory_movement", "idx_inventory_movement_origin"))
                .containsExactly("original_movement_id");
        verifyInventoryTransaction(source, jdbc);
        beforeRows.forEach((table, rows) -> assertThat(migrationRows(jdbc, table)).isEqualTo(rows));
    }

    /** 单步核验 V21 保留旧审计和库存业务事实以及历史列、索引与迁移。 */
    private static void verifyV21Migration(DriverManagerDataSource source, JdbcTemplate jdbc) {
        var oldAuditSql = """
                SELECT id,actor_user_id,action,resource_type,resource_id,result,before_data,after_data,
                       client_ip,user_agent,trace_id,created_at FROM audit_log ORDER BY id
                """;
        var historySql = "SELECT * FROM flyway_schema_history ORDER BY installed_rank";
        long item = jdbc.queryForObject("SELECT id FROM inventory_item WHERE sku_code='MIGRATION20'", Long.class);
        var inventory = new InventoryMapper(jdbc);
        inventory.audit(601, "INVENTORY_ITEM_CREATED", item, "{}", "{}");
        var oldAudit = jdbc.queryForList(oldAuditSql);
        assertThat(oldAudit).isNotEmpty();
        var previousTables = new HashSet<>(tables(jdbc));
        var previousColumns = auditComparableColumns(jdbc);
        var previousIndexes = indexes(jdbc);
        var previousHistory = jdbc.queryForList(historySql);
        var previousRows = new java.util.LinkedHashMap<String, List<Map<String, Object>>>();
        for (String table : List.of("user_account", "ticket", "ticket_log", "notification", "task_request",
                "ticket_review", "review_followup", "emergency_case", "dispatch_record", "dispatch_event",
                "ticket_sla_policy", "ticket_sla_escalation", "inventory_item", "inventory_movement")) {
            previousRows.put(table, migrationRows(jdbc, table));
        }
        var next = Flyway.configure().dataSource(source).target("21").load();
        assertThat(next.migrate().migrationsExecuted).isOne();
        assertThat(next.info().current().getVersion().getVersion()).isEqualTo("21");
        assertThat(next.migrate().migrationsExecuted).isZero();
        assertThat(previousTables.add("diagnostic_error")).isTrue();
        assertThat(tables(jdbc)).containsExactlyInAnyOrderElementsOf(previousTables);
        assertThat(auditComparableColumns(jdbc)).containsExactlyElementsOf(previousColumns);
        var newAuditIndexes = Set.of("idx_audit_created_id", "idx_audit_action_created_id", "uk_audit_operation_key");
        assertThat(indexes(jdbc).stream().filter(i -> !"diagnostic_error".equals(i.get("TABLE_NAME"))
                && !("audit_log".equals(i.get("TABLE_NAME")) && newAuditIndexes.contains(i.get("INDEX_NAME")))))
                .containsExactlyElementsOf(previousIndexes);
        var history = jdbc.queryForList(historySql);
        assertThat(history).hasSize(previousHistory.size() + 1);
        assertThat(history.subList(0, previousHistory.size())).isEqualTo(previousHistory);
        assertThat(jdbc.queryForList(oldAuditSql)).isEqualTo(oldAudit);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_log WHERE actor_kind IS NOT NULL OR actor_roles IS NOT NULL
                        OR reason_code IS NOT NULL OR operation_key IS NOT NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM diagnostic_error", Integer.class)).isZero();
        assertThat(indexColumns(jdbc, "audit_log", "idx_audit_created_id")).containsExactly("created_at", "id");
        assertThat(indexColumns(jdbc, "audit_log", "idx_audit_action_created_id"))
                .containsExactly("action", "created_at", "id");
        assertThat(indexColumns(jdbc, "diagnostic_error", "idx_diagnostic_trace_time"))
                .containsExactly("trace_id", "occurred_at", "id");
        assertThat(indexColumns(jdbc, "diagnostic_error", "idx_diagnostic_expiry"))
                .containsExactly("expires_at", "id");
        verifyAuditConstraints(source, jdbc, inventory, item);
        previousRows.forEach((table, rows) -> assertThat(migrationRows(jdbc, table)).isEqualTo(rows));
    }

    /** 旧写入兼容，新唯一键、诊断枚举约束以及库存与审计的同事务失败回滚。 */
    private static void verifyAuditConstraints(DriverManagerDataSource source, JdbcTemplate jdbc,
                                                InventoryMapper inventory, long item) {
        inventory.audit(601, "INVENTORY_ITEM_UPDATED", item, "{}", "{}");
        var auditSql = """
                INSERT INTO audit_log(action,resource_type,result,trace_id,actor_kind,operation_key)
                VALUES ('LOGIN','USER_ACCOUNT','FAILURE','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','ANONYMOUS',?)
                """;
        String operation = "a".repeat(64);
        assertThat(jdbc.update(auditSql, operation)).isOne();
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            var current = inventory.item(item, true);
            assertThat(inventory.updateBalance(current, 1, 2, Timestamp.from(Instant.now()))).isTrue();
            jdbc.update(auditSql, operation);
        })).isInstanceOf(DuplicateKeyException.class);
        assertThat(inventory.item(item, false).onHand()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE operation_key=?",
                Integer.class, operation)).isOne();
        var diagnosticSql = """
                INSERT INTO diagnostic_error(code,trace_id,source_kind,error_kind,route_code,occurred_at,expires_at)
                VALUES ('D-0123456789ABCDEF','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',?,'VUE_ERROR','HOME',
                        '2026-01-01','2026-01-31')
                """;
        assertThatThrownBy(() -> jdbc.update(diagnosticSql, "UNKNOWN")).isInstanceOf(DataAccessException.class);
        assertThat(jdbc.update(diagnosticSql, "CLIENT")).isOne();
        assertThatThrownBy(() -> jdbc.update(diagnosticSql, "CLIENT")).isInstanceOf(DuplicateKeyException.class);
    }

    /** 忽略 V21 新列与审计旧列唯一允许的可空性、索引汇总变化。 */
    private static List<Map<String, Object>> auditComparableColumns(JdbcTemplate jdbc) {
        var newColumns = Set.of("actor_kind", "actor_roles", "reason_code", "operation_key");
        var columns = columns(jdbc).stream().filter(column -> !"diagnostic_error".equals(column.get("TABLE_NAME"))
                && !("audit_log".equals(column.get("TABLE_NAME")) && newColumns.contains(column.get("COLUMN_NAME"))))
                .toList();
        for (var column : columns) {
            if ("audit_log".equals(column.get("TABLE_NAME"))) {
                column.remove("COLUMN_KEY");
                if ("actor_user_id".equals(column.get("COLUMN_NAME")) || "resource_id".equals(column.get("COLUMN_NAME"))) {
                    column.remove("IS_NULLABLE");
                }
            }
        }
        return columns;
    }

    /** 用真实 InnoDB 履行余额和完工流水的同事务原子性、外键与唯一性。 */
    private static void verifyInventoryTransaction(DriverManagerDataSource source, JdbcTemplate jdbc) {
        var mapper = new InventoryMapper(jdbc);
        var time = Timestamp.from(Instant.parse("2026-01-03T00:00:00Z"));
        long sku = mapper.insertItem("MIGRATION20", "迁移验收备件", "测试规格", "件", 3, time);
        assertThatThrownBy(() -> mapper.insertItem("MIGRATION20", "重复规格", "测试规格", "件", 0, time))
                .isInstanceOf(DuplicateKeyException.class);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.executeWithoutResult(status -> {
            var item = mapper.item(sku, true);
            assertThat(mapper.updateBalance(item, 5, 0, time)).isTrue();
            mapper.insertMovement(new InventoryMapper.Entry(item, "RECEIPT", "IN", 5, 5,
                    601, time, "合成入库", null, null, null, "migration20-in", null));
        });
        tx.executeWithoutResult(status -> {
            var item = mapper.item(sku, true);
            assertThat(mapper.updateBalance(item, 3, 2, time)).isTrue();
            mapper.insertMovement(new InventoryMapper.Entry(item, "COMPLETION_USE", "OUT", 2, 3,
                    602, time, null, 61L, 71L, 0, null, null));
            assertThat(mapper.usages(List.of(71L))).hasSize(1);
            status.setRollbackOnly();
        });
        assertThat(mapper.item(sku, false).onHand()).isEqualTo(5);
        assertThat(mapper.usages(List.of(71L))).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory_movement", Integer.class)).isOne();
        assertThatThrownBy(() -> mapper.insertMovement(new InventoryMapper.Entry(
                mapper.item(sku, false), "COMPLETION_USE", "OUT", 2, 3, 602, time,
                null, 61L, 9999L, 0, null, null))).isInstanceOf(DataAccessException.class);
        tx.executeWithoutResult(status -> {
            var item = mapper.item(sku, true);
            assertThat(mapper.updateBalance(item, 3, 2, time)).isTrue();
            mapper.insertMovement(new InventoryMapper.Entry(item, "COMPLETION_USE", "OUT", 2, 3,
                    602, time, null, 61L, 71L, 0, null, null));
        });
        assertThat(mapper.item(sku, false).onHand()).isEqualTo(3);
        assertThat(mapper.usages(List.of(71L))).extracting(InventoryMapper.Usage::quantity).containsExactly(2);
        assertThatThrownBy(() -> mapper.insertMovement(new InventoryMapper.Entry(
                mapper.item(sku, false), "COMPLETION_USE", "OUT", 1, 2, 602, time,
                null, 61L, 71L, 0, null, null))).isInstanceOf(DuplicateKeyException.class);
    }

    /** 调度日志及出箱使用联合主键，其余快照按 id 稳定读取。 */
    private static List<Map<String, Object>> migrationRows(JdbcTemplate jdbc, String table) {
        String key = switch (table) {
            case "dispatch_record" -> "ticket_id,ticket_version";
            case "dispatch_event" -> "event_key,receiver_user_id";
            case "ticket_sla_escalation" -> "ticket_id";
            default -> "id";
        };
        return jdbc.queryForList("SELECT * FROM " + table + " ORDER BY " + key);
    }

    /** 新增覆盖索引只可能改变 overdue 列的 COLUMN_KEY 提示，不是列定义变更。 */
    private static List<Map<String, Object>> slaComparableColumns(JdbcTemplate jdbc) {
        var result = columns(jdbc);
        result.stream().filter(column -> "ticket".equals(column.get("TABLE_NAME"))
                && "overdue".equals(column.get("COLUMN_NAME"))).forEach(column -> column.remove("COLUMN_KEY"));
        return result;
    }

    /** 单独比对原索引，不用 information_schema.columns 的汇总提示推断。 */
    private static List<Map<String, Object>> indexes(JdbcTemplate jdbc) {
        return jdbc.queryForList("""
                SELECT TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX, COLUMN_NAME, NON_UNIQUE, INDEX_TYPE
                FROM information_schema.statistics WHERE table_schema=DATABASE()
                ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX
                """);
    }

    /** 确认新队列索引按预定顺序组成。 */
    private static List<String> indexColumns(JdbcTemplate jdbc, String table, String index) {
        return jdbc.queryForList("""
                SELECT COLUMN_NAME FROM information_schema.statistics
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND INDEX_NAME=?
                ORDER BY SEQ_IN_INDEX
                """, String.class, table, index);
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

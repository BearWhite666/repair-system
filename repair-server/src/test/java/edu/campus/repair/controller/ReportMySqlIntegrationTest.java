package edu.campus.repair.controller;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 仅在显式指定的本机一次性数据库上运行。 */
@EnabledIfEnvironmentVariable(named = "REPORT_MYSQL_TEST_URL", matches = "jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/report_sdlc_test(\\?.*)?")
class ReportMySqlIntegrationTest extends ReportControllerTest {
    /** 在空库执行全部正式迁移。 */
    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("REPORT_MYSQL_TEST_URL"));
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.datasource.username", () -> System.getenv("REPORT_MYSQL_TEST_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("REPORT_MYSQL_TEST_PASSWORD"));
        registry.add("spring.sql.init.mode", () -> "never");
        registry.add("spring.flyway.enabled", () -> true);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate db;
    @org.springframework.beans.factory.annotation.Autowired
    private edu.campus.repair.dev.LocalDemoSeedRunner runner;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.transaction.support.TransactionTemplate tx;

    /** Separate clients cannot run a queue scan concurrently on the same schema. */
    @org.junit.jupiter.api.Test
    void dispatchExcludesSecondSession() {
        var first = new edu.campus.repair.mapper.DispatchQueueMapper(db);
        var second = new edu.campus.repair.mapper.DispatchQueueMapper(db);
        var scans = new java.util.concurrent.atomic.AtomicInteger();
        first.exclusive(() -> second.exclusive(scans::incrementAndGet));
        org.assertj.core.api.Assertions.assertThat(scans.get()).isZero();
        second.exclusive(scans::incrementAndGet);
        org.assertj.core.api.Assertions.assertThat(scans.get()).isOne();
    }

    /** Verify that the V7 demo rule is idempotent and cannot configure a real worker account. */
    @org.junit.jupiter.api.Test
    void localDispatchFixturesOnlyConfigureRegisteredSyntheticWorkers() {
        db.execute("""
                CREATE TABLE IF NOT EXISTS dev_seed_registry (
                  seed_key VARCHAR(128) PRIMARY KEY,target_type VARCHAR(20) NOT NULL,target_key VARCHAR(80) NOT NULL)
                """);
        db.update("DELETE FROM dev_seed_registry");
        for (long worker : new long[]{210L, 211L}) {
            db.update("INSERT INTO user_account(id,username,password_hash) VALUES (?,?,?)", worker,
                    "seed-dispatch-" + worker, "unused");
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM `role` WHERE code='WORKER'", worker);
            db.update("INSERT INTO user_profile(user_id,display_name,employee_no,source_person_key) VALUES (?,?,?,?)",
                    worker, "Fixture " + worker, Long.toString(20269121000000L + worker),
                    worker == 210L ? "local-dev-v3:account:210" : null);
        }
        db.update("INSERT INTO dev_seed_registry VALUES ('local-dev-v3:account:210','account','210')");
        db.update("INSERT INTO dev_seed_registry VALUES ('local-dev-v3:account:211','account','211')");
        for (int i = 0; i < 2; i++) {
            tx.executeWithoutResult(status ->
                    org.springframework.test.util.ReflectionTestUtils.invokeMethod(runner, "seedDispatch"));
        }
        org.assertj.core.api.Assertions.assertThat(db.queryForList(
                "SELECT worker_id FROM dispatch_worker_profile ORDER BY worker_id", Long.class)).containsExactly(210L);
        org.assertj.core.api.Assertions.assertThat(db.queryForObject(
                "SELECT on_duty FROM dispatch_worker_profile WHERE worker_id=210", Boolean.class)).isFalse();
        org.assertj.core.api.Assertions.assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isZero();
    }
}

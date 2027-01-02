package edu.campus.repair.controller;

import edu.campus.repair.support.PipelineTestEnvironment;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Tag;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 在独立的真实 MySQL 库重放工单事务合同。 */
@Tag("mysql")
class TaskMySqlContractTest extends TaskOperationsTest {
    @Autowired
    private JdbcTemplate clockDatabase;

    /** JDBC 实际会话须与队列 UTC 截止时间一致，即使 MySQL 系统时区不是 UTC。 */
    @Test
    void dispatchTimestampUsesUtcSession() {
        assertThat(clockDatabase.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        assertThat(clockDatabase.queryForObject(
                "SELECT ABS(TIMESTAMPDIFF(SECOND, UTC_TIMESTAMP(3), ?))", Long.class,
                Timestamp.from(Instant.now()))).isLessThan(3L);
        clockDatabase.update("""
                INSERT INTO dispatch_job(ticket_id,state,reason,available_at)
                VALUES (1,'WAITING','NO_CANDIDATE',UTC_TIMESTAMP(3)-INTERVAL 60 SECOND)
                """);
        assertThat(clockDatabase.queryForObject("""
                SELECT COUNT(*) FROM dispatch_job WHERE ticket_id=1 AND state='WAITING' AND available_at<=?
                """, Integer.class, Timestamp.from(Instant.now()))).isEqualTo(1);
    }

    /** 注册通过预检的专用库，并完整重放生产迁移。 */
    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        PipelineTestEnvironment.mysql(registry, "tp_task_contract");
    }
}

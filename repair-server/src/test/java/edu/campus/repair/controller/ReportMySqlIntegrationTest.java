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
}

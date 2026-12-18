package edu.campus.repair.controller;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Reuses the users HTTP contracts against an explicitly supplied disposable MySQL database. */
@EnabledIfEnvironmentVariable(named = "USERS_MYSQL_TEST_URL", matches = "jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/users_sdlc_test.*")
class UserAdminMySqlIntegrationTest extends UserAdminControllerTest {
    /** Full Flyway migration and tests use only the explicitly supplied disposable database. */
    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("USERS_MYSQL_TEST_URL"));
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.datasource.username", () -> System.getenv("USERS_MYSQL_TEST_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("USERS_MYSQL_TEST_PASSWORD"));
        registry.add("spring.sql.init.mode", () -> "never");
        registry.add("spring.flyway.enabled", () -> true);
    }
}

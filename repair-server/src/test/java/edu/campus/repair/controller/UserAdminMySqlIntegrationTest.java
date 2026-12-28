package edu.campus.repair.controller;

import edu.campus.repair.support.PipelineTestEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Reuses the users HTTP contracts against an explicitly supplied disposable MySQL database. */
@org.junit.jupiter.api.Tag("mysql")
class UserAdminMySqlIntegrationTest extends UserAdminControllerTest {
    /** Full Flyway migration and tests use only the explicitly supplied disposable database. */
    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        PipelineTestEnvironment.mysql(registry, "users_sdlc_test");
    }
}

package edu.campus.repair.config;

import edu.campus.repair.RepairApplication;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies production bootstrap on a freshly migrated, disposable MySQL database. */
@EnabledIfEnvironmentVariable(named = "BOOTSTRAP_MYSQL_TEST_URL",
        matches = "jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/bootstrap_sdlc_test(?:\\?.*)?")
class AdminBootstrapMySqlIntegrationTest {
    private static final String EXPECTED_STAFF_NUMBER = "E-2024-0317-00001";

    @Test
    void firstAdministratorUsesStaffFormatAndKeepsNumberOnRestart() {
        String url = System.getenv("BOOTSTRAP_MYSQL_TEST_URL");
        String user = System.getenv().getOrDefault("IT_DB_USERNAME", "root");
        String password = System.getenv().getOrDefault("IT_DB_PASSWORD", "");
        Flyway.configure().dataSource(url, user, password).load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_account", Integer.class)).isZero();
        jdbc.update("""
                INSERT INTO user_numbering_org (org_code, college_id, college_name, department_name)
                VALUES ('0317', 'bootstrap-test-college', 'Test college', 'Test department')
                """);

        Long firstId;
        try (ConfigurableApplicationContext context = start(url, user, password)) {
            assertThat(context.getBeansOfType(AdminBootstrap.class)).hasSize(1);
            firstId = assertIssuedAdministrator(jdbc);
        }
        try (ConfigurableApplicationContext context = start(url, user, password)) {
            assertThat(context.getBeansOfType(AdminBootstrap.class)).hasSize(1);
            assertThat(assertIssuedAdministrator(jdbc)).isEqualTo(firstId);
        }
    }

    private ConfigurableApplicationContext start(String url, String user, String password) {
        return new SpringApplicationBuilder(RepairApplication.class).web(WebApplicationType.SERVLET).run(
                "--spring.profiles.active=bootstrap-verification", "--server.port=0",
                "--spring.datasource.url=" + url, "--spring.datasource.username=" + user,
                "--spring.datasource.password=" + password, "--spring.sql.init.mode=never",
                "--spring.flyway.enabled=true", "--app.bootstrap.admin-org-code=0317",
                "--app.bootstrap.admin-start-year=2024", "--app.bootstrap.admin-username=bootstrap-fixture",
                "--app.bootstrap.admin-password=BootstrapFixture!123");
    }

    private Long assertIssuedAdministrator(JdbcTemplate jdbc) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_account", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT p.employee_no FROM user_profile p
                JOIN user_role ur ON p.user_id = ur.user_id JOIN `role` r ON ur.role_id = r.id
                WHERE r.code = 'ADMIN' AND p.person_type = 'STAFF'
                  AND p.start_year = 2024 AND p.issued_org_code = '0317'
                """, String.class)).isEqualTo(EXPECTED_STAFF_NUMBER);
        assertThat(jdbc.queryForObject("""
                SELECT last_serial FROM college_number_sequence WHERE college_id = 'bootstrap-test-college'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT must_change_password FROM user_account", Boolean.class)).isTrue();
        return jdbc.queryForObject("SELECT id FROM user_account", Long.class);
    }
}

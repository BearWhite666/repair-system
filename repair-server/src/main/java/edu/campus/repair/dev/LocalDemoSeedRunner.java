package edu.campus.repair.dev;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.UserAdminModels.Edit;
import edu.campus.repair.service.UserAdminService;
import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Explicitly machine-bound, insert-only local development fixtures. */
@Component
@DependsOnDatabaseInitialization
public final class LocalDemoSeedRunner implements ApplicationRunner, Ordered {
    private static final Logger LOG = LoggerFactory.getLogger(LocalDemoSeedRunner.class);
    private static final String LOCK = "repair.local-demo-seeding";
    private static final String PREFIX = "local-dev-v3:";
    private final DataSource dataSource;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final ObjectProvider<Flyway> flyway;
    private final UserAdminService users;
    private final ObjectMapper json;
    private final boolean enabled;

    /** Receive the application database, transaction and migration services. */
    public LocalDemoSeedRunner(DataSource dataSource, JdbcClient jdbc, TransactionTemplate transactions,
                               ObjectProvider<Flyway> flyway, UserAdminService users, ObjectMapper json,
                               @Value("${app.dev-seed.enabled:false}") boolean enabled) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.flyway = flyway;
        this.users = users;
        this.json = json;
        this.enabled = enabled;
    }

    @Override
    public int getOrder() {
        return LOWEST_PRECEDENCE;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!enabled || "true".equalsIgnoreCase(System.getenv("CI"))) {
            return;
        }
        Path dir = rulesDirectory(Path.of("").toAbsolutePath());
        if (dir == null) {
            return;
        }
        Path marker = dir.resolve(".enabled");
        String allowedUuid = Files.readString(marker).trim();
        if (!allowedUuid.matches("[0-9a-fA-F-]{36}")) {
            throw new IllegalStateException("Local demo seed marker is not bound to a MySQL instance");
        }
        try (Connection lock = dataSource.getConnection()) {
            if (!localRepairUrl(lock.getMetaData().getURL()) || !"repair".equals(lock.getCatalog())) {
                LOG.warn("Local demo data skipped: this connection is not the expected local repair database");
                return;
            }
            try (var statement = lock.createStatement(); var result = statement.executeQuery("SELECT @@server_uuid")) {
                if (!result.next() || !allowedUuid.equalsIgnoreCase(result.getString(1))) {
                    LOG.warn("Local demo data skipped: MySQL instance differs from the local marker");
                    return;
                }
            }
            try (var statement = lock.prepareStatement("SELECT GET_LOCK(?, 15)")) {
                statement.setString(1, LOCK);
                try (var result = statement.executeQuery()) {
                    if (!result.next() || result.getInt(1) != 1) {
                        throw new IllegalStateException("Could not obtain the local demo database lock");
                    }
                }
            }
            try {
                var history = flyway.getIfAvailable();
                if (history == null || history.info().current() == null) {
                    throw new IllegalStateException("Local demo seeding requires completed Flyway migrations");
                }
                String migration = history.info().current().getVersion().getVersion();
                int version = Integer.parseInt(migration);
                List<Rule> plans = readPlans(dir, version);
                jdbc.sql("""
                        CREATE TABLE IF NOT EXISTS dev_seed_registry (
                            seed_key VARCHAR(128) PRIMARY KEY,
                            target_type VARCHAR(20) NOT NULL,
                            target_key VARCHAR(80) NOT NULL,
                            created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
                        ) ENGINE=InnoDB
                        """).update();
                var summary = transactions.execute(status -> seed(plans));
                LOG.info("Local demo seed finished: {} new organizations, {} new buildings, {} new accounts, {} registered accounts skipped",
                        summary[0], summary[1], summary[2], summary[3]);
            } finally {
                try (var statement = lock.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                    statement.setString(1, LOCK);
                    statement.executeQuery().close();
                }
            }
        }
    }

    static Path rulesDirectory(Path work) {
        for (Path dir : List.of(work.resolve("dev-seed"), work.resolve("repair-server/dev-seed"))) {
            if (!Files.isSymbolicLink(dir)
                    && Files.isRegularFile(dir.resolve(".enabled"), LinkOption.NOFOLLOW_LINKS)) {
                return dir;
            }
        }
        return null;
    }

    static boolean localRepairUrl(String jdbcUrl) {
        if (jdbcUrl == null || !jdbcUrl.startsWith("jdbc:mysql://")) {
            return false;
        }
        try {
            var parsed = URI.create(jdbcUrl.substring(5));
            return parsed.getUserInfo() == null
                    && parsed.getFragment() == null
                    && ("127.0.0.1".equals(parsed.getHost()) || "localhost".equalsIgnoreCase(parsed.getHost()))
                    && (parsed.getPort() == -1 || parsed.getPort() == 3306)
                    && "/repair".equals(parsed.getPath());
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    List<Rule> readPlans(Path dir, int schemaVersion) throws java.io.IOException {
        if (schemaVersion < 3) {
            throw new IllegalStateException("Local demo rules require Flyway V3 or later");
        }
        List<Rule> rules = new ArrayList<>();
        try (var entries = Files.list(dir)) {
            for (Path file : entries.filter(p -> p.getFileName().toString().matches("V[0-9]+__[a-z_]+\\.json")).toList()) {
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IllegalStateException("Invalid demo rule file");
                }
                int version = Integer.parseInt(file.getFileName().toString().split("__")[0].substring(1));
                if (version < 3 || version > schemaVersion) {
                    continue;
                }
                Rule rule = json.readValue(file.toFile(), Rule.class);
                if (version != rule.version()) {
                    throw new IllegalStateException("Demo rule file version mismatch");
                }
                rules.add(rule);
            }
        }
        rules.sort(java.util.Comparator.comparingInt(Rule::version));
        for (int i = 0; i <= schemaVersion - 3; i++) {
            int expected = i + 3;
            if (i >= rules.size() || rules.get(i).version() != expected) {
                throw new IllegalStateException("Missing or duplicate demo rule for Flyway V" + expected);
            }
        }
        if (rules.size() != schemaVersion - 2) {
            throw new IllegalStateException("Duplicate demo rule");
        }
        return rules;
    }

    private int[] seed(List<Rule> rules) {
        int[] summary = new int[4];
        for (Rule rule : rules) {
            if ("skip".equals(rule.action()) && rule.version() > 3
                    && rule.reason() != null && !rule.reason().isBlank()) {
                continue;
            }
            if (rule.version() == 7 && "dispatch".equals(rule.action())) {
                seedDispatch();
                continue;
            }
            if (rule.version() != 3 || !"profile-catalogs".equals(rule.action())) {
                throw new IllegalStateException("Unknown local demo recipe for Flyway V" + rule.version());
            }
            applyProfiles(rule, summary);
        }
        return summary;
    }

    private void applyProfiles(Rule rule, int[] summary) {
        int max = rule.targetUsers();
        if (max < 1 || max > 100 || rule.startYear() < 1000 || rule.startYear() > Year.now().getValue()
                || rule.organizations().isEmpty() || rule.buildings().isEmpty()
                || rule.surnames().isEmpty() || rule.givenNames().isEmpty()) {
            throw new IllegalStateException("Invalid V3 local demo rule");
        }
        Set<String> orgCodes = new HashSet<>();
        for (Organization org : rule.organizations()) {
            if (org.code() == null || !org.code().matches("97[0-9]{2}") || !orgCodes.add(org.code())
                    || org.collegeId() == null || !org.collegeId().startsWith("fixture-")
                    || !Set.of("STUDENT", "STAFF").contains(org.type())) {
                throw new IllegalStateException("Use reserved demo-only organization codes");
            }
            String key = PREFIX + "org:" + org.code();
            if (registered(key)) {
                continue;
            }
            jdbc.sql("""
                    INSERT INTO user_numbering_org(org_code,college_id,college_name,department_name,person_type,active)
                    VALUES (:code,:collegeId,:college,:department,:type,TRUE)
                    """).param("code", org.code()).param("collegeId", org.collegeId()).param("college", org.college())
                    .param("department", org.department()).param("type", org.type()).update();
            register(key, "organization", org.code());
            summary[0]++;
        }
        for (Building building : rule.buildings()) {
            if (building.code() == null || !building.code().startsWith("fixture-")) {
                throw new IllegalStateException("Use reserved demo-only building codes");
            }
            String key = PREFIX + "building:" + building.code();
            if (registered(key)) {
                continue;
            }
            jdbc.sql("""
                    INSERT INTO user_building_option(building_code,campus_name,zone_name,building_name,active)
                    VALUES (:code,:campus,:zone,:name,TRUE)
                    """).param("code", building.code()).param("campus", building.campus())
                    .param("zone", building.zone()).param("name", building.name()).update();
            register(key, "building", building.code());
            summary[1]++;
        }
        for (int i = 0; i < max; i++) {
            String serial = String.format(Locale.ROOT, "%03d", i + 1);
            String key = PREFIX + "account:" + serial;
            if (registered(key)) {
                summary[3]++;
                continue;
            }
            String username = "campus-user-" + serial;
            if (jdbc.sql("SELECT COUNT(*) FROM user_account WHERE username=:name")
                    .param("name", username).query(Long.class).single() > 0) {
                throw new IllegalStateException("Existing account would collide with local demo data");
            }
            int orgIndex = i % rule.organizations().size();
            var org = rule.organizations().get(orgIndex);
            var building = rule.buildings().get((i + i / rule.organizations().size()) % rule.buildings().size());
            var name = rule.surnames().get((i / rule.givenNames().size()) % rule.surnames().size())
                    + rule.givenNames().get(i % rule.givenNames().size());
            boolean worker = "STAFF".equals(org.type()) && i % 5 == 2;
            var account = users.createForLocalSeed(new Edit(username, name, null, null, worker ? "WORKER" : "REPORTER",
                    "ACTIVE", null, org.type(), rule.startYear(), org.code(), key, null, null, null,
                    null, building.code(), null));
            register(key, "account", account.id());
            summary[2]++;
        }
    }


    private void seedDispatch() {
        // Only existing, ledger-owned fixtures with the original source key can receive local demo configuration.
        var workers = jdbc.sql("""
                SELECT a.id FROM dev_seed_registry d JOIN user_account a ON CAST(a.id AS CHAR)=d.target_key
                JOIN user_profile p ON p.user_id=a.id AND p.source_person_key=d.seed_key
                JOIN user_role ur ON ur.user_id=a.id JOIN `role` r ON r.id=ur.role_id
                WHERE d.seed_key LIKE 'local-dev-v3:account:%' AND d.target_type='account'
                    AND a.status='ACTIVE' AND r.code='WORKER' ORDER BY a.id LIMIT 100
                """).query(Long.class).list();
        var categories = jdbc.sql("SELECT id FROM category WHERE status='ENABLED' ORDER BY sort_order,id LIMIT 12")
                .query(Long.class).list();
        var buildings = jdbc.sql("""
                SELECT b.building_code FROM user_building_option b JOIN dev_seed_registry d ON d.target_key=b.building_code
                WHERE d.seed_key LIKE 'local-dev-v3:building:%' AND b.active=TRUE ORDER BY b.building_code LIMIT 12
                """).query(String.class).list();
        int index = 0;
        for (long id : workers) {
            String key = "local-dev-v7:dispatch-worker:" + id;
            if (registered(key)) {
                continue;
            }
            if (jdbc.sql("SELECT COUNT(*) FROM dispatch_worker_profile WHERE worker_id=:id")
                    .param("id", id).query(Integer.class).single() == 0) {
                jdbc.sql("INSERT INTO dispatch_worker_profile(worker_id,max_load) VALUES (:id,:load)")
                        .param("id", id).param("load", 3 + index % 4).update();
                for (long category : categories) {
                    jdbc.sql("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES (:id,:category)")
                            .param("id", id).param("category", category).update();
                }
                if (!buildings.isEmpty()) {
                    jdbc.sql("INSERT INTO dispatch_worker_building(worker_id,building_code) VALUES (:id,:building)")
                            .param("id", id).param("building", buildings.get(index % buildings.size())).update();
                }
                index++;
            }
            register(key, "dispatch-worker", Long.toString(id));
        }
        LOG.info("Local dispatch fixture: {} new worker configurations; existing configurations preserved", index);
    }

    private boolean registered(String key) {
        return jdbc.sql("SELECT COUNT(*) FROM dev_seed_registry WHERE seed_key=:key")
                .param("key", key).query(Long.class).single() > 0;
    }

    private void register(String key, String kind, String target) {
        jdbc.sql("INSERT INTO dev_seed_registry(seed_key,target_type,target_key) VALUES (:key,:kind,:target)")
                .param("key", key).param("kind", kind).param("target", target).update();
    }

    record Rule(int version, String action, int targetUsers, int startYear, List<Organization> organizations,
                List<Building> buildings, List<String> surnames, List<String> givenNames, String reason) { }

    record Organization(String code, String collegeId, String college, String department, String type) { }

    record Building(String code, String campus, String zone, String name) { }
}

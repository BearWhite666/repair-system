package edu.campus.repair.support;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Locale;
import org.springframework.test.context.DynamicPropertyRegistry;

/** 连接本轮专用实例，并在任何迁移或写入前校验实例及库的身份。 */
public final class PipelineTestEnvironment {
    /** 仅提供静态夹具配置。 */
    private PipelineTestEnvironment() {
    }

    /** 已核验的专用 MySQL 连接配置。 */
    public record Database(String url, String user, String password) {
    }

    /** 提供必填的本轮配置。 */
    public static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("缺少隔离测试配置 " + name);
        }
        return value;
    }

    /** 解析专用回环端口并拒绝服务默认端口。 */
    public static int port(String name, int defaultPort) {
        int port = Integer.parseInt(required(name));
        if (port < 1024 || port > 65535 || port == defaultPort) {
            throw new IllegalArgumentException("专用测试端口无效 " + name);
        }
        return port;
    }

    /** 返回工作目录 target 下本轮创建的隔离目录，禁止重定向到其他位置。 */
    public static Path storage() {
        try {
            Path supplied = Path.of(required("TEST_PIPELINE_STORAGE"));
            Path target = Path.of("target").toRealPath();
            Path directory = supplied.toRealPath();
            if (!supplied.isAbsolute() || !Files.isDirectory(directory)
                    || !target.equals(directory.getParent())
                    || !directory.getFileName().toString().matches("test-pipeline-[a-f0-9]{12}")) {
                throw new IllegalStateException("隔离附件目录应在 repair-server/target 下");
            }
            return directory;
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("隔离附件目录不可用", ex);
        }
    }

    /** 使用最小权限账号只读核验 MySQL 实例、库与空库状态。 */
    public static Database database(String schema) {
        String uuid = required("TEST_PIPELINE_MYSQL_UUID").toLowerCase(Locale.ROOT);
        if (!uuid.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new IllegalArgumentException("测试 MySQL server_uuid 无效");
        }
        String url = "jdbc:mysql://127.0.0.1:" + port("TEST_PIPELINE_MYSQL_PORT", 3306) + "/" + schema
                + "?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&connectTimeout=3000";
        String password = required("TEST_PIPELINE_MYSQL_PASSWORD");
        try (var connection = DriverManager.getConnection(url, schema, password);
                var statement = connection.createStatement()) {
            try (var result = statement.executeQuery("""
                        SELECT @@server_uuid, DATABASE(), SUBSTRING_INDEX(CURRENT_USER(), '@', 1),
                               (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE())
                        """)) {
                if (!result.next() || !uuid.equalsIgnoreCase(result.getString(1)) || !schema.equals(result.getString(2))
                        || !schema.equals(result.getString(3)) || result.getInt(4) != 0) {
                    throw new IllegalStateException("MySQL 实例、账号或空库预检失败 " + schema);
                }
            }
            verifyGrants(statement, schema);
        } catch (SQLException ex) {
            throw new IllegalStateException("连接专用测试库失败 " + schema, ex);
        }
        return new Database(url, schema, password);
    }

    /** 拒绝全局特权、角色授权、转授权和其他数据库权限。 */
    private static void verifyGrants(java.sql.Statement statement, String schema) throws SQLException {
        String literalSchema = " ON `" + schema.replace("_", "\\_") + "`.* TO ";
        boolean schemaGrant = false;
        try (var grants = statement.executeQuery("SHOW GRANTS")) {
            while (grants.next()) {
                String grant = grants.getString(1);
                if (grant.startsWith("GRANT USAGE ON *.* TO ") && !grant.contains(" WITH GRANT OPTION")) {
                    continue;
                }
                if (!grant.contains(literalSchema) || grant.contains(" WITH GRANT OPTION")) {
                    throw new IllegalStateException("MySQL 测试账号必须仅授权给专用库 " + schema);
                }
                schemaGrant = true;
            }
        }
        if (!schemaGrant) {
            throw new IllegalStateException("缺少预期的 MySQL 专用库授权 " + schema);
        }
    }

    /** 注册已核验的数据源、迁移、存储与禁用外部依赖的属性。 */
    public static void mysql(DynamicPropertyRegistry registry, String schema) {
        Path directory = storage().resolve(schema);
        Database database = database(schema);
        registry.add("spring.datasource.url", database::url);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.datasource.username", database::user);
        registry.add("spring.datasource.password", database::password);
        registry.add("spring.datasource.hikari.jdbc-url", database::url);
        registry.add("spring.sql.init.mode", () -> "never");
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.url", database::url);
        registry.add("spring.flyway.user", database::user);
        registry.add("spring.flyway.password", database::password);
        registry.add("spring.flyway.schemas", database::user);
        registry.add("report.storage", directory::toString);
        registry.add("report.ai.url", () -> "");
        registry.add("app.dev-seed.enabled", () -> false);
        registry.add("app.bootstrap.admin-org-code", () -> "");
        registry.add("notification.delivery.mode", () -> "DIRECT");
    }
}

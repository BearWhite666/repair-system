package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.security.JwtClaims;
import edu.campus.repair.common.security.TokenStore;
import edu.campus.repair.entity.AccountStatus;
import edu.campus.repair.entity.RoleCode;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.entity.UserProfile;
import edu.campus.repair.mapper.RoleMapper;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.mapper.UserProfileMapper;
import edu.campus.repair.util.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import edu.campus.repair.support.PipelineTestEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

/**
 * 认证接口与安全集成测试（真实 MySQL）：TC-auth-I-01..05 与 TC-global-S-04。
 *
 * <p>每个用例前仅重置专用测试实例中的合成账号与令牌。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
@ActiveProfiles("test")
@org.junit.jupiter.api.Tag("mysql")
class AuthMySqlIntegrationTest {
    private static final String PASSWORD = "Init#12345";
    private static final String NEW_PASSWORD = "NewPass1!";
    private static final String UNAUTHORIZED_MESSAGE = "BAD_CREDENTIALS: 学号、工号或密码错误";
    private static final Pattern BCRYPT_COST_12 = Pattern.compile("^\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}$");
    private static final Path EVIDENCE_DIR = Path.of(System.getProperty("evidence.dir", "target/evidence"));
    private static final String PASSWORD_HASH = new BCryptPasswordEncoder(12).encode(PASSWORD);

    @LocalServerPort
    private int port;
    private RestTemplate rest;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private UserAccountMapper userAccountMapper;
    @Autowired
    private UserProfileMapper userProfileMapper;
    @Autowired
    private RoleMapper roleMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private TokenStore tokenStore;
    @Autowired
    private StringRedisTemplate redis;
    @Value("${app.jwt.secret}")
    private String jwtSecret;

    /**
     * 测试账号：登录名、角色、是否首登未改密、是否禁用。
     *
     * @param username 登录名
     * @param role 角色
     * @param mustChangePassword 是否首登未改密
     * @param disabled 是否禁用
     */
    private record SeedAccount(String username, RoleCode role, boolean mustChangePassword, boolean disabled) {
    }

    /**
     * 一次 HTTP 交换：步骤、方法、路径、请求体、HTTP 状态码、响应 JSON。
     *
     * @param step 步骤说明
     * @param method 方法名
     * @param path 路径
     * @param requestBody 请求体；无请求体时为 null
     * @param status HTTP 状态码
     * @param response 响应 JSON
     */
    private record Exchange(String step, String method, String path, Object requestBody, int status, JsonNode response) {
    }

    /**
     * 越权矩阵的一行：交换内容、期望 HTTP 状态码、期望业务码。
     *
     * @param exchange 交换内容
     * @param expectedStatus 期望 HTTP 状态码；为 null 表示只要求不被 401/403 拦截
     * @param expectedCode 期望业务码；为 null 表示不校验
     */
    private record Row(Exchange exchange, Integer expectedStatus, Integer expectedCode) {
    }

    private static final List<SeedAccount> ACCOUNTS = List.of(
            new SeedAccount("reporter1", RoleCode.REPORTER, false, false),
            new SeedAccount("first1", RoleCode.REPORTER, true, false),
            new SeedAccount("worker1", RoleCode.WORKER, false, false),
            new SeedAccount("admin1", RoleCode.ADMIN, false, false),
            new SeedAccount("disabled1", RoleCode.REPORTER, false, true)
    );

    /**
     * 把数据源指向环境变量给出的测试库。
     *
     * @param registry 动态属性
     */
    @DynamicPropertySource
    static void testDatabase(DynamicPropertyRegistry registry) {
        PipelineTestEnvironment.mysql(registry, "tp_auth");
        int redisPort = PipelineTestEnvironment.port("TEST_PIPELINE_REDIS_PORT", 6379);
        String expectedRunId = PipelineTestEnvironment.required("TEST_PIPELINE_REDIS_RUN_ID");
        if (!expectedRunId.matches("[a-f0-9]{40}")) {
            throw new IllegalArgumentException("Redis run_id 格式无效");
        }
        var redisConfig = new org.springframework.data.redis.connection.RedisStandaloneConfiguration(
                "127.0.0.1", redisPort);
        var connectionFactory = new org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory(redisConfig);
        connectionFactory.afterPropertiesSet();
        try (var connection = connectionFactory.getConnection()) {
            requireRedisRunId(connection.serverCommands().info("server"));
        } finally {
            connectionFactory.destroy();
        }
        registry.add("spring.data.redis.url", () -> "redis://127.0.0.1:" + redisPort + "/15");
        registry.add("spring.data.redis.host", () -> "127.0.0.1");
        registry.add("spring.data.redis.port", () -> redisPort);
        registry.add("spring.data.redis.database", () -> "15");
        registry.add("spring.data.redis.password", () -> "");
    }

    /**
     * 使用 JDK HttpClient，避免 HttpURLConnection 在 401 响应上重试认证导致请求失败；4xx 响应按普通响应返回。
     */
    @BeforeEach
    void setUpHttpClient() {
        rest = new RestTemplate(new JdkClientHttpRequestFactory());
        rest.setErrorHandler(new DefaultResponseErrorHandler() {
            @Override
            public boolean hasError(ClientHttpResponse response) {
                return false;
            }
        });
    }

    /**
     * 每个用例前把测试账号恢复到初始状态；首次执行时写入账号、角色关联与资料。
     */
    @BeforeEach
    void resetAccounts() {
        flushRedis();
        for (SeedAccount account : ACCOUNTS) {
            List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT id FROM user_account WHERE username = ?", Long.class, account.username());
            AccountStatus status = account.disabled() ? AccountStatus.DISABLED : AccountStatus.ACTIVE;
            if (ids.isEmpty()) {
                createUser(account, status);
                continue;
            }
            jdbcTemplate.update("""
                    UPDATE user_account
                    SET password_hash = ?, status = ?, must_change_password = ?, token_version = 0,
                        failed_login_count = 0, locked_until = NULL
                    WHERE id = ?
                    """, PASSWORD_HASH, status.name(), account.mustChangePassword(), ids.get(0));
        }
    }

    /**
     * 清空测试 Redis 库（database=15）。
     */
    private void flushRedis() {
        redis.execute((RedisCallback<Void>) connection -> {
            requireRedisRunId(connection.serverCommands().info("server"));
            connection.serverCommands().flushDb();
            return null;
        });
    }

    /** 在同一条 Redis 连接执行任何清库操作前确认实例归属。 */
    private static void requireRedisRunId(java.util.Properties server) {
        if (server == null || !PipelineTestEnvironment.required("TEST_PIPELINE_REDIS_RUN_ID")
                .equals(server.getProperty("run_id"))) {
            throw new IllegalStateException("Redis 实例校验失败，拒绝清理数据");
        }
    }

    /**
     * TC-auth-I-01：合法 REPORTER 登录成功，返回 token 与角色。
     */
    @Test
    void i01ValidReporterLogsIn() {
        Exchange exchange = call("合法 REPORTER 登录", POST, "/api/auth/login", null, loginBody("reporter1", PASSWORD));

        writeEvidence("TC-auth-I-01.json", List.of(exchange));

        assertResult(exchange, HttpStatus.OK, 0);
        JsonNode data = exchange.response().path("data");
        assertThat(data.path("token").asText()).isNotBlank();
        assertThat(data.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(data.path("expiresIn").asLong()).isEqualTo(7200L);
        assertThat(texts(data.at("/user/roles"))).containsExactly("REPORTER");
        assertThat(data.at("/user/mustChangePassword").asBoolean()).isFalse();
    }

    /**
     * TC-auth-I-02：错误密码、不存在、禁用、锁定均返回 40101，不返回 token，文案不区分原因；输入块校验返回 40001。
     */
    @Test
    void i02InvalidLoginsReturnSame40101() {
        List<Exchange> exchanges = new ArrayList<>();
        exchanges.add(call("合法账号输入错误密码", POST, "/api/auth/login", null, loginBody("reporter1", "WrongPass1!")));
        exchanges.add(call("不存在的账号", POST, "/api/auth/login", null, loginBody("no_such_user", PASSWORD)));
        exchanges.add(call("禁用账号 + 正确密码", POST, "/api/auth/login", null, loginBody("disabled1", PASSWORD)));
        exchanges.add(call("禁用账号 + 错误密码", POST, "/api/auth/login", null, loginBody("disabled1", "WrongPass1!")));

        for (int attempt = 1; attempt <= 5; attempt++) {
            exchanges.add(call("连续输错第 " + attempt + " 次", POST, "/api/auth/login", null,
                    loginBody("worker1", "WrongPass1!")));
        }
        exchanges.add(call("已锁定账号 + 正确密码", POST, "/api/auth/login", null, loginBody("worker1", PASSWORD)));
        exchanges.add(call("已锁定账号 + 错误密码", POST, "/api/auth/login", null, loginBody("worker1", "WrongPass1!")));

        List<Exchange> rejectedLogins = List.copyOf(exchanges);
        exchanges.add(call("用户名为空", POST, "/api/auth/login", null, rawLoginBody("", PASSWORD)));
        exchanges.add(call("用户名 65 位", POST, "/api/auth/login", null, rawLoginBody("u".repeat(65), PASSWORD)));
        exchanges.add(call("密码为空", POST, "/api/auth/login", null, loginBody("reporter1", "")));
        exchanges.add(call("密码 65 位", POST, "/api/auth/login", null, loginBody("reporter1", "Ab1!" + "a".repeat(61))));
        List<Exchange> invalidInputs = List.copyOf(exchanges.subList(rejectedLogins.size(), exchanges.size()));
        exchanges.add(call("密码 7 位", POST, "/api/auth/login", null, loginBody("reporter1", "Ab1!aaa")));
        exchanges.add(call("密码 8 位但错误", POST, "/api/auth/login", null, loginBody("reporter1", "Ab1!aaab")));
        exchanges.add(call("密码 64 位但错误", POST, "/api/auth/login", null, loginBody("reporter1", "Ab1!" + "a".repeat(60))));
        List<Exchange> validLengthWrongPasswords = List.copyOf(exchanges.subList(exchanges.size() - 3, exchanges.size()));

        writeEvidence("TC-auth-I-02.json", exchanges);

        for (Exchange exchange : rejectedLogins) {
            assertResult(exchange, HttpStatus.UNAUTHORIZED, 40101);
            assertThat(exchange.response().path("data").isNull()).as("%s → data 为空", exchange.step()).isTrue();
            assertThat(exchange.response().path("message").asText()).as("%s → 文案", exchange.step())
                    .isEqualTo(UNAUTHORIZED_MESSAGE);
        }
        for (Exchange exchange : invalidInputs) {
            assertResult(exchange, HttpStatus.BAD_REQUEST, 40001);
        }
        for (Exchange exchange : validLengthWrongPasswords) {
            assertResult(exchange, HttpStatus.UNAUTHORIZED, 40101);
            assertThat(exchange.response().path("message").asText()).isEqualTo(UNAUTHORIZED_MESSAGE);
        }

        Map<String, Object> worker = accountRow("worker1");
        assertThat(((Number) worker.get("failed_login_count")).intValue()).isEqualTo(5);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT locked_until IS NOT NULL FROM user_account WHERE username = 'worker1'", Boolean.class)).isTrue();
        assertThat(((Number) accountRow("disabled1").get("failed_login_count")).intValue()).isZero();
    }

    /**
     * TC-auth-I-03：REPORTER 令牌调用管理员接口返回 40301，响应不含用户数据。
     */
    @Test
    void i03ReporterCannotCallAdminApi() {
        Exchange exchange = call("REPORTER 调管理员接口", GET, "/api/admin/users", login("reporter1"), null);

        writeEvidence("TC-auth-I-03.json", List.of(exchange));

        assertResult(exchange, HttpStatus.FORBIDDEN, 40301);
        assertThat(exchange.response().path("data").isNull()).isTrue();
    }

    /**
     * TC-auth-I-04：首登未改密令牌访问业务接口与管理员接口返回 40302，改密接口可进入。
     */
    @Test
    void i04FirstLoginTokenOnlyReachesPasswordChange() {
        String token = login("first1");

        Exchange formOptions = call("首登未改密 → 业务接口", GET, "/api/reports/form-options", token, null);
        Exchange adminUsers = call("首登未改密 → 管理员接口", GET, "/api/admin/users", token, null);
        Exchange wrongOldPassword = call("首登未改密 → 改密接口（当前密码错误，证明请求已进入服务层）",
                POST, "/api/auth/change-password", token, changeBody("WrongPass1!", NEW_PASSWORD));

        writeEvidence("TC-auth-I-04.json", List.of(formOptions, adminUsers, wrongOldPassword));

        assertResult(formOptions, HttpStatus.FORBIDDEN, 40302);
        assertResult(adminUsers, HttpStatus.FORBIDDEN, 40302);
        assertResult(wrongOldPassword, HttpStatus.UNAUTHORIZED, 40101);
    }

    /**
     * TC-auth-I-05：首登改密成功返回新 token，初始密码与旧 token 不再可用。
     */
    @Test
    void i05FirstLoginPasswordChangeInvalidatesInitialPassword() {
        String firstLoginToken = login("first1");

        Exchange change = call("首登未改密提交合规新密码", POST, "/api/auth/change-password", firstLoginToken,
                changeBody(PASSWORD, NEW_PASSWORD));
        Exchange oldPasswordLogin = call("再用初始密码登录", POST, "/api/auth/login", null, loginBody("first1", PASSWORD));
        Exchange newPasswordLogin = call("用新密码登录", POST, "/api/auth/login", null, loginBody("first1", NEW_PASSWORD));
        Exchange oldTokenMe = call("改密前的 token 访问当前用户", GET, "/api/auth/me", firstLoginToken, null);

        writeEvidence("TC-auth-I-05.json", List.of(change, oldPasswordLogin, newPasswordLogin, oldTokenMe));

        assertResult(change, HttpStatus.OK, 0);
        assertThat(change.response().at("/data/token").asText()).isNotBlank().isNotEqualTo(firstLoginToken);
        assertThat(change.response().at("/data/user/mustChangePassword").asBoolean()).isFalse();
        assertResult(oldPasswordLogin, HttpStatus.UNAUTHORIZED, 40101);
        assertResult(newPasswordLogin, HttpStatus.OK, 0);
        assertThat(texts(newPasswordLogin.response().at("/data/user/roles"))).containsExactly("REPORTER");
        assertResult(oldTokenMe, HttpStatus.UNAUTHORIZED, 40101);

        Map<String, Object> first1 = accountRow("first1");
        assertThat((Boolean) first1.get("must_change_password")).isFalse();
        assertThat(((Number) first1.get("token_version")).intValue()).isEqualTo(1);
    }

    /**
     * TC-auth-I-06：登录写入 Redis allowlist；删除 jti 或登出后旧 token 返回 40101。
     */
    @Test
    void i06TokenAllowlistControlsAccess() {
        String token = login("reporter1");
        JwtClaims claims = jwtUtil.parse(token);
        Exchange meWithEntry = call("登录后 token 在 allowlist → 当前用户", GET, "/api/auth/me", token, null);
        tokenStore.delete(claims.jti());
        Exchange meWithoutEntry = call("删除 Redis jti 后 → 当前用户", GET, "/api/auth/me", token, null);

        String logoutToken = login("worker1");
        JwtClaims logoutClaims = jwtUtil.parse(logoutToken);
        Exchange logout = call("登出（删除 Redis jti）", POST, "/api/auth/logout", logoutToken, null);
        Exchange meAfterLogout = call("登出后旧 token → 当前用户", GET, "/api/auth/me", logoutToken, null);

        writeEvidence("TC-auth-I-06.json", List.of(meWithEntry, meWithoutEntry, logout, meAfterLogout));

        assertResult(meWithEntry, HttpStatus.OK, 0);
        assertResult(meWithoutEntry, HttpStatus.UNAUTHORIZED, 40101);
        assertResult(logout, HttpStatus.OK, 0);
        assertResult(meAfterLogout, HttpStatus.UNAUTHORIZED, 40101);
        assertThat(tokenStore.isActive(logoutClaims.jti(), logoutClaims.userId())).isFalse();
    }

    /**
     * TC-global-S-04：三级角色越权矩阵全部返回约定错误码；JWT 为 HS256/2h；密码为 cost 12 的 BCrypt；响应无密码字段。
     *
     * @throws IOException JSON 解析失败
     */
    @Test
    void s04PrivilegeMatrixAndSecurityControls() throws IOException {
        String reporterToken = login("reporter1");
        String workerToken = login("worker1");
        String adminToken = login("admin1");
        String firstLoginToken = login("first1");
        long reporterId = ((Number) accountRow("reporter1").get("id")).longValue();

        List<Row> matrix = new ArrayList<>(List.of(
                row("未登录 → 当前用户", GET, "/api/auth/me", null, null, 401, 40101),
                row("未登录 → 管理员接口", GET, "/api/admin/users", null, null, 401, 40101),
                row("未登录 → 改密", POST, "/api/auth/change-password", null, changeBody(PASSWORD, NEW_PASSWORD), 401, 40101),
                row("REPORTER → 管理员接口", GET, "/api/admin/users", reporterToken, null, 403, 40301),
                row("WORKER → 管理员接口", GET, "/api/admin/users", workerToken, null, 403, 40301),
                row("首登未改密 → 业务接口", GET, "/api/reports/form-options", firstLoginToken, null, 403, 40302),
                row("首登未改密 → 管理员接口", GET, "/api/admin/users", firstLoginToken, null, 403, 40302),
                row("首登未改密 → 当前用户", GET, "/api/auth/me", firstLoginToken, null, 200, 0),
                row("REPORTER → 当前用户", GET, "/api/auth/me", reporterToken, null, 200, 0),
                row("WORKER → 当前用户", GET, "/api/auth/me", workerToken, null, 200, 0),
                row("ADMIN → 当前用户", GET, "/api/auth/me", adminToken, null, 200, 0),
                row("ADMIN → 用户管理列表", GET, "/api/admin/users", adminToken, null, 200, 0),
                row("篡改签名 → 当前用户", GET, "/api/auth/me", tampered(reporterToken), null, 401, 40101),
                row("过期令牌 → 当前用户", GET, "/api/auth/me", expired(reporterId), null, 401, 40101)
        ));
        jdbcTemplate.update("""
                UPDATE user_account SET status = 'DISABLED', token_version = token_version + 1 WHERE username = 'worker1'
                """);
        matrix.add(row("账号被禁用后的旧令牌 → 当前用户", GET, "/api/auth/me", workerToken, null, 401, 40101));

        Map<String, Object> review = new LinkedHashMap<>();
        review.put("matrix", matrixEvidence(matrix));
        review.put("jwt", jwtReview(adminToken));
        review.put("bcrypt", bcryptReview());
        review.put("responseFieldNames", responseFieldNames(matrix.stream().map(Row::exchange).toList()));
        writeEvidence("TC-global-S-04.json", review);

        for (Row row : matrix) {
            if (row.expectedStatus() != null) {
                assertResult(row.exchange(), HttpStatus.valueOf(row.expectedStatus()), row.expectedCode());
            } else {
                assertThat(row.exchange().status()).as("%s → HTTP 状态", row.exchange().step()).isNotIn(401, 403);
            }
        }
        assertThat(texts(matrix.get(8).exchange().response().at("/data/roles"))).containsExactly("REPORTER");
        assertThat(texts(matrix.get(9).exchange().response().at("/data/roles"))).containsExactly("WORKER");
        assertThat(texts(matrix.get(10).exchange().response().at("/data/roles"))).containsExactly("ADMIN");
    }

    /**
     * 把越权矩阵转成证据条目：请求、期望与实际结果、响应。
     *
     * @param matrix 矩阵
     * @return 证据条目
     */
    private List<Map<String, Object>> matrixEvidence(List<Row> matrix) {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (Row row : matrix) {
            Exchange exchange = row.exchange();
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("step", exchange.step());
            entry.put("request", exchange.method() + " " + exchange.path());
            entry.put("status", exchange.status());
            entry.put("code", exchange.response().path("code").asInt());
            entry.put("expectedStatus", row.expectedStatus());
            entry.put("expectedCode", row.expectedCode());
            entry.put("message", exchange.response().path("message").asText());
            entry.put("response", exchange.response());
            entries.add(entry);
        }
        return entries;
    }

    /**
     * 发起越权矩阵的一行请求。
     *
     * @param step 步骤说明
     * @param method 方法
     * @param path 路径
     * @param token 令牌；不带令牌时为 null
     * @param body 请求体；无请求体时为 null
     * @param expectedStatus 期望 HTTP 状态码；为 null 表示只要求不被 401/403 拦截
     * @param expectedCode 期望业务码；为 null 表示不校验
     * @return 矩阵行
     */
    private Row row(String step, HttpMethod method, String path, String token, Object body,
                    Integer expectedStatus, Integer expectedCode) {
        return new Row(call(step, method, path, token, body), expectedStatus, expectedCode);
    }

    /**
     * 登录并返回 token。
     *
     * @param username 登录名
     * @return token
     */
    private String login(String username) {
        Exchange exchange = call("登录 " + username, POST, "/api/auth/login", null, loginBody(username, PASSWORD));
        assertResult(exchange, HttpStatus.OK, 0);
        return exchange.response().at("/data/token").asText();
    }

    /**
     * 发起一次 HTTP 请求并记录交换内容。
     *
     * @param step 步骤说明
     * @param method 方法
     * @param path 路径
     * @param token 令牌；不带令牌时为 null
     * @param body 请求体；无请求体时为 null
     * @return 交换内容
     */
    private Exchange call(String step, HttpMethod method, String path, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        ResponseEntity<JsonNode> response = rest.exchange(
                URI.create("http://127.0.0.1:" + port + path), method, new HttpEntity<>(body, headers), JsonNode.class);
        return new Exchange(step, method.name(), path, body, response.getStatusCode().value(), response.getBody());
    }

    /**
     * 构造登录请求体。
     *
     * @param username 登录名
     * @param password 密码
     * @return 请求体
     */
    private static Map<String, String> loginBody(String username, String password) {
        return rawLoginBody(testNumber(username), password);
    }

    private static Map<String, String> rawLoginBody(String employeeNo, String password) {
        return Map.of("employeeNo", employeeNo, "password", password);
    }

    /**
     * 构造改密请求体。
     *
     * @param oldPassword 当前密码
     * @param newPassword 新密码
     * @return 请求体
     */
    private static Map<String, String> changeBody(String oldPassword, String newPassword) {
        return Map.of("oldPassword", oldPassword, "newPassword", newPassword);
    }

    /**
     * 翻转签名中的一个字节，重编码为 base64url；保证签名一定不匹配。
     *
     * @param token 原令牌
     * @return 被篡改的令牌
     */
    private static String tampered(String token) {
        String[] parts = token.split("\\.");
        byte[] signature = Base64.getUrlDecoder().decode(parts[2]);
        signature[0] ^= 0x01;
        String forged = Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        return parts[0] + "." + parts[1] + "." + forged;
    }

    /**
     * 用服务端密钥签发一枚已过期的令牌。
     *
     * @param userId 用户 ID
     * @return 过期令牌
     */
    private String expired(long userId) {
        Date issuedAt = Date.from(Instant.now().minusSeconds(7200 + 60));
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .issuer("campus-repair")
                .claim("tv", 0)
                .issuedAt(issuedAt)
                .expiration(Date.from(issuedAt.toInstant().plusSeconds(7200)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    /**
     * 检查令牌契约：算法 HS256、签发者、声明齐全、有效期 7200 秒。
     *
     * @param token 令牌
     * @return 检查结果
     * @throws IOException JSON 解析失败
     */
    private Map<String, Object> jwtReview(String token) throws IOException {
        Base64.Decoder decoder = Base64.getUrlDecoder();
        String[] parts = token.split("\\.");
        JsonNode header = objectMapper.readTree(decoder.decode(parts[0]));
        JsonNode payload = objectMapper.readTree(decoder.decode(parts[1]));
        long lifetime = payload.path("exp").asLong() - payload.path("iat").asLong();
        List<String> claims = new ArrayList<>();
        payload.fieldNames().forEachRemaining(claims::add);

        assertThat(header.path("alg").asText()).isEqualTo("HS256");
        assertThat(payload.path("iss").asText()).isEqualTo("campus-repair");
        assertThat(lifetime).isEqualTo(7200L);
        assertThat(claims).contains("sub", "roles", "perms", "tv", "mcp", "jti", "iat", "exp");

        Map<String, Object> review = new LinkedHashMap<>();
        review.put("alg", header.path("alg").asText());
        review.put("iss", payload.path("iss").asText());
        review.put("claims", claims);
        review.put("lifetimeSeconds", lifetime);
        return review;
    }

    /**
     * 检查库中全部密码哈希都是 cost 12 的 BCrypt，且能校验测试密码。
     *
     * @return 每个账号的哈希前缀
     */
    private List<Map<String, Object>> bcryptReview() {
        List<Map<String, Object>> review = new ArrayList<>();
        for (Map<String, Object> row : jdbcTemplate.queryForList("SELECT username, password_hash FROM user_account ORDER BY id")) {
            String hash = (String) row.get("password_hash");
            assertThat(hash).as("%s 的密码哈希", row.get("username")).matches(BCRYPT_COST_12);
            review.add(Map.of("username", row.get("username"), "hashPrefix", hash.substring(0, 7)));
        }

        String reporterHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM user_account WHERE username = 'reporter1'", String.class);
        assertThat(passwordEncoder.matches(PASSWORD, reporterHash)).isTrue();
        assertThat(passwordEncoder.matches("WrongPass1!", reporterHash)).isFalse();
        return review;
    }

    /**
     * 收集矩阵中所有响应出现过的字段名，并断言不含密码字段。
     *
     * @param exchanges 交换内容
     * @return 字段名集合
     */
    private static Set<String> responseFieldNames(List<Exchange> exchanges) {
        Set<String> names = new TreeSet<>();
        for (Exchange exchange : exchanges) {
            collectFieldNames(exchange.response(), names);
        }
        assertThat(names).doesNotContain("password", "passwordHash", "oldPassword", "newPassword");
        return names;
    }

    /**
     * 递归收集 JSON 对象的字段名。
     *
     * @param node JSON 节点
     * @param names 字段名集合
     */
    private static void collectFieldNames(JsonNode node, Set<String> names) {
        if (node == null || node.isValueNode()) {
            return;
        }
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                names.add(entry.getKey());
                collectFieldNames(entry.getValue(), names);
            });
            return;
        }
        node.forEach(item -> collectFieldNames(item, names));
    }

    /**
     * 读取账号行：id、失败次数、锁定截止、首登标记、token 版本。
     *
     * @param username 登录名
     * @return 账号行
     */
    private Map<String, Object> accountRow(String username) {
        return jdbcTemplate.queryForMap("""
                SELECT id, failed_login_count, locked_until, must_change_password, token_version
                FROM user_account WHERE username = ?
                """, username);
    }

    /**
     * 断言一次交换的 HTTP 状态码与业务码。
     *
     * @param exchange 交换内容
     * @param status 期望 HTTP 状态码
     * @param code 期望业务码
     */
    private static void assertResult(Exchange exchange, HttpStatus status, int code) {
        assertThat(exchange.status()).as("%s → HTTP 状态", exchange.step()).isEqualTo(status.value());
        assertThat(exchange.response().path("code").asInt()).as("%s → 业务码", exchange.step()).isEqualTo(code);
    }

    /**
     * 把 JSON 数组的元素转成字符串列表。
     *
     * @param array JSON 数组
     * @return 字符串列表
     */
    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(item -> values.add(item.asText()));
        return values;
    }

    /**
     * 写测试账号、角色关联与资料。
     *
     * @param account 测试账号
     * @param status 账号状态
     */
    private void createUser(SeedAccount account, AccountStatus status) {
        UserAccount user = new UserAccount();
        user.setUsername(account.username());
        user.setPasswordHash(PASSWORD_HASH);
        user.setStatus(status);
        user.setMustChangePassword(account.mustChangePassword());
        userAccountMapper.insert(user);
        userAccountMapper.insertUserRole(user.getId(), roleMapper.selectByCode(account.role()).getId());

        UserProfile profile = new UserProfile();
        profile.setUserId(user.getId());
        profile.setDisplayName(account.username());
        profile.setEmployeeNo(testNumber(account.username()));
        userProfileMapper.insert(profile);
    }

    /**
     * 把证据写成 JSON 文件。
     *
     * @param fileName 文件名
     * @param content 证据内容
     */
    private void writeEvidence(String fileName, Object content) {
        try {
            Files.createDirectories(EVIDENCE_DIR);
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(EVIDENCE_DIR.resolve(fileName).toFile(), content);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Stable numeric login fixture for each test account. */
    private static String testNumber(String username) {
        return "reporter1".equals(username) ? "2026031700001"
                : "202" + String.format(java.util.Locale.ROOT, "%010d", Integer.toUnsignedLong(username.hashCode()));
    }
}

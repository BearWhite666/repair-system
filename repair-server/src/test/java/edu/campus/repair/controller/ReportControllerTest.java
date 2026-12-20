package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用真实 H2 事务验证建单路径。 */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:report;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "report.storage=target/report-test", "report.ai.url="})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReportControllerTest {
    @Autowired
    private edu.campus.repair.service.RulePrefillService rules;

    /** 受控本地模拟服务，逐次验证降级后仍能建单。 */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "report.performance", matches = "true")
    void degrade() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        server.setExecutor(pool);
        server.createContext("/", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                String path = exchange.getRequestURI().getPath();
                if (path.equals("/AI_TIMEOUT")) {
                    try {
                        Thread.sleep(2800);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }
                byte[] bytes = (path.equals("/AI_INVALID") ? "bad" : "{\"categoryId\":10}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var csv = new StringBuilder("scenario,sample,milliseconds,http_status\n");
        try {
            for (String scenario : List.of("AI", "AI_UNAVAILABLE", "AI_INVALID", "AI_TIMEOUT")) {
                String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/" + scenario;
                org.springframework.test.util.ReflectionTestUtils.setField(rules, "endpoint", url);
                org.springframework.test.util.ReflectionTestUtils.setField(rules, "token", scenario.equals("AI_UNAVAILABLE") ? "" : "test");
                var times = new java.util.ArrayList<Long>();
                for (int i = 1; i <= 20; i++) {
                    long start = System.nanoTime();
                    var suggestion = rules.suggest("图书馆3楼西侧灯不亮");
                    long ms = (System.nanoTime() - start) / 1000000;
                    times.add(ms);
                    assertThat(suggestion.get("source")).isEqualTo(scenario.equals("AI") ? "AI" : "RULE");
                    assertThat(suggestion.get("reason")).isEqualTo(scenario.equals("AI") ? null : scenario);
                    suggestion.put("description", "图书馆3楼西侧灯不亮");
                    mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(suggestion))).andExpect(status().isCreated());
                    csv.append(scenario).append(',').append(i).append(',').append(ms).append(",201\n");
                }
                times.sort(Long::compareTo);
                assertThat(times.get(18)).isLessThanOrEqualTo(3000L);
            }
            java.nio.file.Files.writeString(java.nio.file.Path.of("target/report-performance.csv"), csv);
        } finally {
            server.stop(0);
            pool.shutdownNow();
            org.springframework.test.util.ReflectionTestUtils.setField(rules, "endpoint", "");
            org.springframework.test.util.ReflectionTestUtils.setField(rules, "token", "");
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate db;
    @Autowired
    private ObjectMapper json;

    /** 重建隔离测试数据。 */
    @BeforeEach
    void seed() {
        for (String table : List.of("ticket_log", "file_attachment", "ticket", "audit_log", "category", "user_account", "user_building_option")) {
            db.update("DELETE FROM " + table);
        }
        db.update("INSERT INTO user_account(id,username,password_hash) VALUES(100,'test','unused')");
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
    }

    /** 组装已认证身份。 */
    private RequestPostProcessor as(String role) {
        var user = new CurrentUser(100, "test", "测试", List.of(role), List.of(), false);
        return authentication(new UsernamePasswordAuthenticationToken(user, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /** 工作区权限、目录与离线建议。 */
    @Test
    void options() throws Exception {
        mvc.perform(get("/api/reports/form-options").with(as("WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/reports/form-options").with(as("REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.buildings[0].code").value("A"));
        mvc.perform(post("/api/reports/prefill").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"图书馆3楼西侧灯不亮\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.source").value("RULE")).andExpect(jsonPath("$.data.room").value("3楼西侧"))
                .andExpect(jsonPath("$.data.categoryId").value("10")).andExpect(jsonPath("$.data.reason").value("AI_UNAVAILABLE"));
    }

    /** 附件部分失败回滚、重放及已绑定保护。 */
    @Test
    void create() throws Exception {
        var part = new MockMultipartFile("file", "../test.jpg", "image/jpeg", new byte[] {-1, -40, -1, 0});
        String result = mvc.perform(multipart("/api/files").file(part).with(as("REPORTER"))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(result).at("/data/id").asLong();
        String form = """
                {"description":"灯","categoryId":10,"building":"图书馆","room":"201","priority":"HIGH","fileIds":[%d]}
                """.formatted(id);
        mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(form.replace("]", ",999999]"))).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT state FROM file_attachment", String.class)).isEqualTo("TEMP");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket", Integer.class)).isZero();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key", "K1").content(form)).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.status").value("PENDING"));
        }
        mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "K1").content(form.replace("201", "202"))).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT stage FROM file_attachment", String.class)).isEqualTo("CREATE");
        var created = db.queryForObject("SELECT created_at FROM ticket", java.sql.Timestamp.class);
        var deadline = db.queryForObject("SELECT sla_deadline FROM ticket", java.sql.Timestamp.class);
        assertThat(deadline.getTime() - created.getTime()).isEqualTo(14400000L);
        assertThat(db.queryForObject("SELECT action FROM ticket_log", String.class)).isEqualTo("CREATE");
        assertThat(db.queryForObject("SELECT action FROM audit_log", String.class)).isEqualTo("REPORT_CREATE");
        mvc.perform(get("/api/files/" + id).with(as("REPORTER"))).andExpect(status().isOk());
        String storage = db.queryForObject("SELECT storage_key FROM file_attachment", String.class);
        java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("target/report-test", storage));
    }

    /** 空描述、超长描述及附件超限均不落库。 */
    @Test
    void invalidInputs() throws Exception {
        for (String text : List.of("", "灯".repeat(1001), "灯")) {
            var payload = java.util.Map.of("description", text, "categoryId", 10, "building", "图书馆",
                    "room", "301", "priority", "NORMAL", "fileIds", List.of(1, 2, 3, 4));
            mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(payload))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001))
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith(
                            text.isEmpty() ? "DESCRIPTION_REQUIRED" : text.length() > 1000 ? "DESCRIPTION_TOO_LONG" : "ATTACHMENT_LIMIT")));
        }
        var big = new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[6 * 1024 * 1024]);
        mvc.perform(multipart("/api/files").file(big).with(as("REPORTER"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM file_attachment", Integer.class)).isZero();
    }

    /** 建单结果可立即经“我的工单”列表、详情与时间线读回。 */
    @Test
    void progressAfterCreate() throws Exception {
        var reporter = as("REPORTER");
        var response = mvc.perform(post("/api/reports").with(reporter).contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "progress-after-create").content("""
                {"description":"图书馆的照明灯不亮","categoryId":10,"building":"图书馆","room":"301","priority":"NORMAL"}
                """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var ticket = json.readTree(response).path("data");
        String id = ticket.path("id").asText();
        assertThat(id).matches("[1-9][0-9]*");
        mvc.perform(get("/api/tickets?scope=mine").with(reporter))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.items[0].id").value(id));
        mvc.perform(get("/api/tickets/" + id + "?scope=mine").with(reporter))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ticketNo").value(ticket.path("ticketNo").asText()))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
        mvc.perform(get("/api/tickets/" + id + "/timeline?scope=mine").with(reporter))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].action").value("CREATE"));
    }

    /** 并发重放只能创建一次。 */
    @Test
    void concurrentReplay() throws Exception {
        var start = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<String> submit = () -> {
            start.await(5, java.util.concurrent.TimeUnit.SECONDS);
            String response = mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key", "parallel").content("""
                    {"description":"灯","categoryId":10,"building":"图书馆","room":"201","priority":"LOW"}
                    """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            return json.readTree(response).at("/data/ticketNo").asText();
        };
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(submit);
            var second = pool.submit(submit);
            assertThat(first.get()).matches("RP[0-9]{8}-[A-Z2-7]{6}").isEqualTo(second.get());
            assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket", Integer.class)).isOne();
        } finally {
            pool.shutdownNow();
        }
    }
}

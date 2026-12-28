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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用真实 H2 事务验证建单路径。 */
@SpringBootTest(properties = {"dispatch.scheduler.initial-delay-ms=3600000", "emergency.initial-ms=3600000",
        "spring.datasource.url=jdbc:h2:mem:report;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "report.storage=target/report-test", "report.ai.url="})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "emergency-simulation"})
@org.springframework.context.annotation.Import(EmergencyFixture.class)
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
    @Autowired
    private edu.campus.repair.service.DispatchDelivery delivery;

    @Autowired
    private EmergencyFixture simulator;
    @Autowired
    private edu.campus.repair.service.EmergencyPoller poller;

    /** 重建隔离测试数据。 */
    @BeforeEach
    void seed() {
        simulator.reset();
        for (String table : List.of("emergency_sim_inbox", "emergency_log", "emergency_report",
                "emergency_case", "notification", "dispatch_event", "dispatch_record", "dispatch_job", "ticket_log",
                "file_attachment", "ticket", "dispatch_worker_building", "dispatch_worker_skill", "dispatch_worker_profile",
                "audit_log", "user_role", "user_profile", "category", "user_account", "user_building_option")) {
            db.update("DELETE FROM " + table);
        }
        db.update("INSERT INTO user_account(id,username,password_hash) VALUES(100,'test','unused')");
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
    }

    /** 组装已认证身份。 */
    private RequestPostProcessor as(String role) {
        return as(100, role);
    }

    private RequestPostProcessor as(long id, String role) {
        var user = new CurrentUser(id, "test", "测试", List.of(role), List.of(), false);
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

    @Test
    void dispatchAutomaticallyAndNotifyOnlyAssignedWorker() throws Exception {
        prepareWorker(200L, true, true, 5);
        prepareWorker(201L, true, false, 5);
        prepareWorker(202L, false, true, 5);
        long id = createDispatchTicket();
        assertThat(db.queryForObject("SELECT state FROM dispatch_job WHERE ticket_id=?", String.class, id)).isEqualTo("READY");
        delivery.runBatch();
        delivery.runBatch();
        mvc.perform(get("/api/tickets/{id}/timeline?scope=mine", id).with(as("REPORTER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[1].action").value("DISPATCH"))
                .andExpect(jsonPath("$.data[1].actorName").value("系统"));
        mvc.perform(get("/api/worker/tasks").with(as(200, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(1));
        mvc.perform(get("/api/worker/tasks").with(as(201, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(0));
        mvc.perform(get("/api/tickets/{id}", id).with(as(201, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/notifications").with(as(200, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unread").value(1));
        long notice = db.queryForObject("SELECT id FROM notification WHERE receiver_user_id=200", Long.class);
        mvc.perform(put("/api/notifications/{id}/read", notice).with(as(201, "WORKER"))).andExpect(status().isNotFound());
        mvc.perform(put("/api/notifications/{id}/read", notice).with(as(200, "WORKER"))).andExpect(status().isOk());
        mvc.perform(get("/api/notifications").with(as(200, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unread").value(0));
    }

    @Test
    void dispatchNoCandidateAndTenConcurrentRequests() throws Exception {
        role(100, "ADMIN");
        prepareWorker(200, false, true, 5);
        long id = createDispatchTicket();
        delivery.runBatch();
        mvc.perform(get("/api/admin/dispatch/queue?reason=NO_CANDIDATE").with(as("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        assertThat(assign(id)).isEqualTo(400);
        delivery.runBatch();
        mvc.perform(get("/api/notifications").with(as("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unread").value(1));
        mvc.perform(put("/api/worker/me/duty").with(as(200, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"onDuty\":true}")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/tickets/{id}/dispatch-candidates", id).with(as("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].workerId").value("200"));
        assertThat(concurrent(java.util.Collections.nCopies(10, id))).containsExactlyInAnyOrder(
                200, 409, 409, 409, 409, 409, 409, 409, 409, 409);
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record WHERE ticket_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification WHERE receiver_user_id=200", Integer.class)).isEqualTo(1);
    }

    @Test
    void dispatchDifferentTicketsCannotOverbookLastSlot() throws Exception {
        prepareWorker(200, true, true, 1);
        assertThat(concurrent(List.of(createDispatchTicket(), createDispatchTicket()))).containsExactlyInAnyOrder(200, 400);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket WHERE assignee_id=200", Integer.class)).isEqualTo(1);
    }

    @Autowired
    private edu.campus.repair.service.DispatchWorkerService workers;
    @Autowired
    private org.springframework.transaction.support.TransactionTemplate transactions;

    /** Disable periodic polling so only committed duty and configuration events can assign. */
    @Test
    void dispatchAfterCommitOnly() throws Exception {
        prepareWorker(200, false, true, 1);
        long first = createDispatchTicket();
        delivery.runBatch();
        org.springframework.test.util.ReflectionTestUtils.setField(delivery, "enabled", true);
        try {
            transactions.executeWithoutResult(tx -> {
                workers.changeDuty(200, true);
                tx.setRollbackOnly();
            });
            assertThat(db.queryForObject("SELECT state FROM dispatch_job WHERE ticket_id=?", String.class, first))
                    .isEqualTo("WAITING");
            workers.changeDuty(200, true);
            awaitAssignment(first);
            long second = createDispatchTicket();
            delivery.runBatch();
            workers.save(200, new edu.campus.repair.service.DispatchWorkerService.Setup(
                    (Integer) workers.duty(200).get("version"), 2, List.of("10"), List.of("A")), 100);
            awaitAssignment(second);
            db.update("INSERT INTO category(id,name) VALUES(11,'Other')");
            long third = createDispatchTicket();
            db.update("UPDATE ticket SET category_id=11 WHERE id=?", third);
            delivery.runBatch();
            workers.save(200, new edu.campus.repair.service.DispatchWorkerService.Setup(
                    (Integer) workers.duty(200).get("version"), 3, List.of("10", "11"), List.of("A")), 100);
            awaitAssignment(third);
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(delivery, "enabled", false);
        }
    }

    /** Await an asynchronous assignment without triggering a manual scan. */
    private void awaitAssignment(long id) {
        org.awaitility.Awaitility.await().untilAsserted(() -> assertThat(db.queryForObject(
                "SELECT assignee_id FROM ticket WHERE id=?", Long.class, id)).isEqualTo(200L));
    }

    /** Do not enroll historical orders, retry failed work or bypass backoff. */
    @Test
    void dispatchExcludesIneligibleJobs() throws Exception {
        prepareWorker(200, true, true, 5);
        db.update("DELETE FROM dispatch_job WHERE ticket_id=?", createDispatchTicket());
        db.update("UPDATE dispatch_job SET state='FAILED' WHERE ticket_id=?", createDispatchTicket());
        db.update("UPDATE dispatch_job SET available_at='2030-01-01 00:00:00' WHERE ticket_id=?", createDispatchTicket());
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_job", Integer.class)).isEqualTo(2);
    }

    /** An automatic scan and a manual claim compete for the same worker. */
    @Test
    void dispatchRacesManualClaim() throws Exception {
        prepareWorker(200, true, true, 1);
        long id = createDispatchTicket();
        createDispatchTicket();
        var scan = java.util.concurrent.CompletableFuture.runAsync(delivery::runBatch);
        concurrent(List.of(id));
        scan.join();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket WHERE assignee_id=200", Integer.class)).isEqualTo(1);
    }

    /** Restoring capacity must favor the older submission even if the newer one claims HIGH. */
    @Test
    void dispatchRetriesWithoutOverbooking() throws Exception {
        prepareWorker(200, true, true, 1);
        long busy = createDispatchTicket();
        delivery.runBatch();
        long first = createDispatchTicket();
        long last = createDispatchTicket();
        db.update("UPDATE ticket SET priority='LOW',created_at='2025-01-01 00:00:00' WHERE id=?", first);
        db.update("UPDATE ticket SET priority='HIGH' WHERE id=?", last);
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_job WHERE state='WAITING'", Integer.class)).isEqualTo(2);
        db.update("UPDATE ticket SET status='COMPLETED' WHERE id=?", busy);
        var other = java.util.concurrent.CompletableFuture.runAsync(delivery::runBatch);
        delivery.runBatch();
        other.join();
        assertThat(db.queryForList("SELECT id FROM ticket WHERE assignee_id=200 ORDER BY created_at", Long.class))
                .containsExactly(first, busy);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT attempts FROM dispatch_job WHERE ticket_id=?", Integer.class, last)).isZero();
    }

    /** Verify both sides of the keyset page boundary and reminder deduplication. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {19, 20, 21})
    void dispatchSkipsUnmatchedPage(int count) throws Exception {
        role(100, "ADMIN");
        prepareWorker(200, true, true, 1);
        db.update("INSERT INTO category(id,name) VALUES(11,'Other')");
        for (int i = 0; i < count; i++) {
            db.update("UPDATE ticket SET category_id=11 WHERE id=?", createDispatchTicket());
        }
        long eligible = createDispatchTicket();
        delivery.runBatch();
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, eligible)).isEqualTo(200L);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE event_type='DISPATCH_PENDING'",
                Integer.class)).isEqualTo(count);
    }

    private List<Integer> concurrent(List<Long> ids) throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(ids.size());
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var work = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (long id : ids) {
                work.add(pool.submit(() -> { start.await(); return assign(id); }));
            }
            start.countDown();
            var codes = new java.util.ArrayList<Integer>();
            for (var task : work) {
                codes.add(task.get(30, java.util.concurrent.TimeUnit.SECONDS));
            }
            return codes;
        } finally {
            pool.shutdownNow();
        }
    }

    private int assign(long id) throws Exception {
        return mvc.perform(post("/api/admin/tickets/{id}/dispatch", id).with(as("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"workerId\":\"200\"}"))
                .andReturn().getResponse().getStatus();
    }

    private void role(long id, String role) {
        if (db.queryForObject("SELECT COUNT(*) FROM `role` WHERE code=?", Integer.class, role) == 0) {
            db.update("INSERT INTO `role`(id,code,name) VALUES(?,?,?)", role.equals("ADMIN") ? 18 : 19, role, role);
        }
        db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM `role` WHERE code=?", id, role);
    }

    @Test
    void workerDirectoryUsesRealCountAndPageSize() throws Exception {
        prepareWorker(201, false, false, 3);
        prepareWorker(200, false, false, 3);
        mvc.perform(get("/api/admin/dispatch/workers").with(as("ADMIN")).param("page", "2").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.size").value(1))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value("201"));
        mvc.perform(get("/api/admin/dispatch/workers").with(as("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.size").value(30))
                .andExpect(jsonPath("$.data.items.length()").value(2));
        mvc.perform(get("/api/admin/dispatch/workers").with(as("ADMIN")).param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    private void prepareWorker(long id, boolean onDuty, boolean local, int cap) throws Exception {
        db.update("INSERT INTO user_account(id,username,password_hash) VALUES(?,?,?)", id, "worker" + id, "unused");
        db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)",
                id, "维修工" + id, Long.toString(20269121000000L + id));
        role(id, "WORKER");
        mvc.perform(put("/api/admin/dispatch/workers/{id}", id).with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(java.util.Map.of("version", -1, "maxLoad", cap, "categoryIds", List.of("10"),
                        "buildingCodes", local ? List.of("A") : List.of())))).andExpect(status().isOk());
        if (onDuty) {
            mvc.perform(put("/api/worker/me/duty").with(as(id, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"onDuty\":true}")).andExpect(status().isOk());
        }
    }

    /** Send a synthetic incident through the real reporter HTTP endpoint. */
    private org.springframework.test.web.servlet.ResultActions emergency(String key, String event, Long ticket)
            throws Exception {
        return emergency(key, event, ticket, "现场描述");
    }

    /** Submit a synthetic description with fixture account and location data. */
    private org.springframework.test.web.servlet.ResultActions emergency(String key, String event, Long ticket, String description)
            throws Exception {
        if (db.queryForObject("SELECT COUNT(*) FROM user_account WHERE id=301", Integer.class) == 0) {
            for (long duty = 301; duty <= 303; duty++) {
                db.update("INSERT INTO user_account(id,username,password_hash) VALUES(?,?,?)", duty, "duty" + duty, "unused");
                role(duty, "ADMIN");
            }
        }
        var body = new java.util.HashMap<String, Object>();
        body.put("eventKey", event);
        if (ticket == null) {
            body.put("form", java.util.Map.of("description", description, "categoryId", 10, "building", "图书馆",
                    "room", "201", "priority", "HIGH"));
        } else {
            body.put("ticketId", ticket);
            body.put("description", "情况恶化");
        }
        return mvc.perform(post("/api/emergencies").with(as("REPORTER")).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)));
    }

    /** Parse the accepted registration. */
    private com.fasterxml.jackson.databind.JsonNode register(String event, Long ticket) throws Exception {
        return json.readTree(emergency(event, event, ticket).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsByteArray()).get("data");
    }

    /** Exercise the explicit duty actions over HTTP. */
    private int action(long id, int version, String name, String outcome) throws Exception {
        return mvc.perform(post("/api/admin/emergencies/{id}/{action}", id, name).with(as("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(java.util.Map.of(
                        "version", version, "outcome", outcome, "reason", "checked"))))
                .andReturn().getResponse().getStatus();
    }

    /** Assert durable state rather than relying on the HTTP receipt. */
    private void phase(long id, String phase) {
        assertThat(db.queryForObject("SELECT phase FROM emergency_case WHERE id=?", String.class, id)).isEqualTo(phase);
    }

    /** Replay saved classifier outcomes with the real H2 dispatch and review services. */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "emergency.model.replay", matches = ".+")
    void emergencyModelReplay() throws Exception {
        assertThat(db.queryForObject("SELECT H2VERSION()", String.class)).isNotBlank();
        var corpusPath = java.nio.file.Path.of(
                "../.BearWhite/sdlc-workflow/build/archive/dispatch/fixtures/emergency-classification.json");
        var input = json.readTree(corpusPath.toFile()).path("cases");
        var report = json.readTree(java.nio.file.Path.of(System.getProperty("emergency.model.replay")).toFile());
        var digest = java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(corpusPath));
        assertThat(report.path("fixtureSha256").asText()).isEqualTo(java.util.HexFormat.of().formatHex(digest));
        var rows = new java.util.HashMap<String, com.fasterxml.jackson.databind.JsonNode>();
        for (var row : report.path("rows")) {
            assertThat(rows.put(row.path("id").asText(), row)).isNull();
        }
        assertThat(rows).isNotEmpty();
        int replayed = 0;
        for (var sample : input) {
            String id = sample.path("id").asText();
            if (!rows.containsKey(id)) {
                continue;
            }
            seed();
            String original = sample.path("duplicateOf").asText(id);
            var response = rows.get(original);
            assertThat(response).as(id).isNotNull();
            replayClassifierSample(sample, original, response);
            replayed++;
        }
        assertThat(replayed).isEqualTo(rows.size());
        System.out.println("EMERGENCY_MODEL_H2_REPLAY_PASSED " + replayed + "/" + input.size());
    }

    /** Assert routing, review, capacity and duplicate handling through the real services. */
    private void replayClassifierSample(com.fasterxml.jackson.databind.JsonNode sample, String key,
                                        com.fasterxml.jackson.databind.JsonNode response) throws Exception {
        prepareWorker(200, true, true, 1);
        long busy = createDispatchTicket();
        delivery.runBatch();
        long ordinary = createDispatchTicket();
        String description = sample.path("input").path("description").asText();
        String transport = sample.path("transport").asText();
        var receipt = replayRegistration(key, description);
        long id = receipt.path("id").asLong();
        long ticket = receipt.path("ticketId").asLong();
        phase(id, "ROUTING");
        assertThat(simulator.calls).isZero();
        if ("DUPLICATE".equals(transport)) {
            assertThat(replayRegistration(key, description)).isEqualTo(receipt);
        }
        var prediction = response.path("prediction");
        simulator.result = prediction.isObject()
                ? new edu.campus.repair.common.dto.EmergencyModels.Result(prediction.path("route").asText(),
                prediction.path("summary").asText()) : null;
        if ("TIMEOUT".equals(transport)) {
            simulator.result = new edu.campus.repair.common.dto.EmergencyModels.Result("HAZARD", "Late response");
            simulator.instant = simulator.instant.plusSeconds(5);
        } else if ("INVALID".equals(transport)) {
            simulator.result = new edu.campus.repair.common.dto.EmergencyModels.Result("UNSUPPORTED", "Invalid response");
        }
        poller.poll();
        String route = response.path("actual").path("route").asText();
        assertThat(route).isIn("ALERT", "REVIEW", "NEEDS_REVIEW");
        boolean alert = "ALERT".equals(route);
        phase(id, alert ? "ALERT" : "REVIEW");
        assertThat(db.queryForObject("SELECT hazard_priority FROM dispatch_job WHERE ticket_id=?", Integer.class, ticket))
                .isEqualTo(alert ? 1 : 0);
        if ("NEEDS_REVIEW".equals(route)) {
            assertThat(db.queryForObject("SELECT summary FROM emergency_case WHERE id=?", String.class, id))
                    .isEqualTo("无法判断，待核查");
        }
        if ("DUPLICATE".equals(transport)) {
            assertThat(replayRegistration(key, description)).isEqualTo(receipt);
            assertThat(simulator.calls).isOne();
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_case", Integer.class)).isOne();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report", Integer.class)).isOne();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_sim_inbox", Integer.class)).isOne();
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record", Integer.class)).isOne();
        db.update("UPDATE ticket SET status='COMPLETED' WHERE id=?", busy);
        db.update("UPDATE dispatch_job SET available_at=? WHERE state IN ('READY','WAITING')",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(1)));
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, busy)).isEqualTo(200L);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, alert ? ticket : ordinary))
                .as("sample %s route %s", sample.path("id").asText(), route)
                .isEqualTo(200L);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, alert ? ordinary : ticket))
                .isNull();
        if (!alert) {
            assertThat(assign(ticket)).isEqualTo(409);
        }
    }

    /** Send the original idempotency and event keys together as the reporter would. */
    private com.fasterxml.jackson.databind.JsonNode replayRegistration(String key, String description) throws Exception {
        return json.readTree(emergency(key, key, null, description).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsByteArray()).get("data");
    }

    /** Exercise MockMVC, H2, and an actual loopback Python process using a controlled upstream. */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "emergency.classifier", matches = "python")
    void emergencyPythonAgent() throws Exception {
        assertThat(db.queryForObject("SELECT H2VERSION()", String.class)).isNotBlank();
        var path = java.nio.file.Path.of(
                "../.BearWhite/sdlc-workflow/build/archive/dispatch/fixtures/emergency-classification.json");
        var expectedSummaries = java.util.Map.of("A01", "现场配电箱持续冒烟",
                "G01", "灯管不亮,请人工核实", "U01", "无法判断，待核查",
                "T01", "无法判断，待核查", "T02", "无法判断，待核查", "H03", "无法判断，待核查");
        int count = 0;
        for (var sample : json.readTree(path.toFile()).path("cases")) {
            String key = sample.path("id").asText();
            if (!expectedSummaries.containsKey(key)) {
                continue;
            }
            seed();
            var signal = sample.path("input");
            db.update("UPDATE category SET name=? WHERE id=10", signal.path("category").asText());
            var receipt = replayRegistration(key, signal.path("description").asText());
            var retry = replayRegistration(key, signal.path("description").asText());
            assertThat(retry).isEqualTo(receipt);
            long id = receipt.path("id").asLong();
            long ticket = receipt.path("ticketId").asLong();
            phase(id, "ROUTING");
            poller.poll();
            boolean alert = "A01".equals(key);
            phase(id, alert ? "ALERT" : "REVIEW");
            assertThat(db.queryForObject("SELECT summary FROM emergency_case WHERE id=?", String.class, id))
                    .as(key).isEqualTo(expectedSummaries.get(key));
            assertThat(db.queryForObject("SELECT hazard_priority FROM dispatch_job WHERE ticket_id=?", Integer.class, ticket))
                    .isEqualTo(alert ? 1 : 0);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_sim_inbox", Integer.class)).isOne();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report", Integer.class)).isOne();
            assertThat(db.queryForObject("SELECT description FROM emergency_report WHERE case_id=?", String.class, id))
                    .isEqualTo(signal.path("description").asText());
            if (!alert) {
                assertThat(assign(ticket)).isEqualTo(409);
            }
            count++;
        }
        assertThat(count).isEqualTo(expectedSummaries.size());
        System.out.println("EMERGENCY_PYTHON_AGENT_H2_PASSED " + count);
    }

    /** Alert without available workers, then prioritize one slot and preserve the existing assignment. */
    @Test
    void emergencyPriorityAndEscalation() throws Exception {
        prepareWorker(200, true, true, 1);
        long busy = createDispatchTicket();
        delivery.runBatch();
        long ordinary = createDispatchTicket();
        var registered = register("incident1", null);
        long id = registered.get("id").asLong();
        long ticket = registered.get("ticketId").asLong();
        phase(id, "ROUTING");
        assertThat(simulator.calls).isZero();
        assertThat(assign(ticket)).isEqualTo(409);
        poller.poll();
        delivery.runBatch();
        phase(id, "ALERT");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record", Integer.class)).isOne();
        simulator.instant = simulator.instant.plusSeconds(9);
        poller.poll();
        assertThat(db.queryForObject("SELECT claimed_by FROM emergency_case WHERE id=?", Long.class, id)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_sim_inbox", Integer.class)).isOne();
        simulator.instant = simulator.instant.plusSeconds(1);
        poller.poll();
        poller.poll();
        assertThat(db.queryForList("SELECT recipient FROM emergency_sim_inbox ORDER BY version", Long.class))
                .containsExactly(301L, 302L);
        assertThat(action(id, 2, "claim", "")).isEqualTo(200);
        simulator.instant = simulator.instant.plusSeconds(30);
        poller.poll();
        assertThat(db.queryForObject("SELECT owner_id FROM emergency_case WHERE id=?", Long.class, id)).isEqualTo(303L);
        db.update("UPDATE ticket SET status='COMPLETED' WHERE id=?", busy);
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, ticket)).isEqualTo(200L);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, ordinary)).isNull();
        assertThat(action(id, 4, "correct", "")).isEqualTo(200);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, ticket)).isEqualTo(200L);
        assertThat(simulator.calls).isOne();
    }

    /** Low risk, failure, timeout and malformed results cannot authorize ordinary dispatch. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"REVIEW", "INVALID", "FAIL", "TIMEOUT", "EMPTY"})
    void emergencyReview(String scenario) throws Exception {
        prepareWorker(200, true, true, 1);
        long ticket = createDispatchTicket();
        long id = register("worse", ticket).get("id").asLong();
        simulator.result = "FAIL".equals(scenario) ? null : new edu.campus.repair.common.dto.EmergencyModels.Result(
                "EMPTY".equals(scenario) ? "HAZARD" : scenario, "EMPTY".equals(scenario) ? "" : "minor");
        if ("TIMEOUT".equals(scenario)) {
            simulator.instant = simulator.instant.plusSeconds(5);
        }
        poller.poll();
        phase(id, "REVIEW");
        delivery.runBatch();
        assertThat(assign(ticket)).isEqualTo(409);
        mvc.perform(get("/api/admin/emergencies/{id}", id).with(as("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.summary").value("REVIEW".equals(scenario) ? "minor" : "无法判断，待核查"))
                .andExpect(jsonPath("$.data.descriptions[0]").value("情况恶化"));
        mvc.perform(get("/api/admin/emergencies/{id}", id).with(as("REPORTER"))).andExpect(status().isForbidden());
        assertThat(action(id, 1, "review", "NORMAL")).isEqualTo(409);
        assertThat(action(id, 1, "claim", "")).isEqualTo(200);
        assertThat(action(id, 1, "claim", "")).isEqualTo(409);
        createDispatchTicket();
        assertThat(action(id, 2, "review", "NORMAL")).isEqualTo(200);
        phase(id, "NORMAL");
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, ticket)).isEqualTo(200L);
    }

    /** Merge duplicate reports and revoke an unexecuted priority before a worker becomes available. */
    @Test
    void emergencyMergeCorrectAndLimit() throws Exception {
        simulator.result = new edu.campus.repair.common.dto.EmergencyModels.Result("REVIEW", "inspect");
        var initial = register("same", null);
        long id = initial.get("id").asLong();
        assertThat(register("same", null)).isEqualTo(initial);
        emergency("another", "same", null).andExpect(status().isAccepted()).andExpect(jsonPath("$.data.id").value(id));
        poller.poll();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_sim_inbox", Integer.class)).isOne();
        assertThat(action(id, 1, "claim", "")).isEqualTo(200);
        assertThat(action(id, 2, "review", "HAZARD")).isEqualTo(200);
        phase(id, "ALERT");
        assertThat(action(id, 3, "correct", "")).isEqualTo(200);
        phase(id, "REVIEW");
        prepareWorker(200, true, true, 1);
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record", Integer.class)).isZero();
        register("different", null);
        emergency("third", "third", null).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.data.submitted").value(false))
                .andExpect(jsonPath("$.message").value("未提交，请联系值班电话 TEST-555-0100"));
        createDispatchTicket();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket", Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_log WHERE case_id=?", Integer.class, id)).isEqualTo(5);
    }

    @Autowired
    private edu.campus.repair.service.EmergencyService emergencies;

    /** A replacement consumer can resume committed work; duplicate and late decisions are harmless. */
    @Test
    void emergencyRestartAndConcurrentClaims() throws Exception {
        long id = register("restart", null).get("id").asLong();
        var replacement = new edu.campus.repair.service.EmergencyPoller(emergencies);
        java.util.concurrent.CompletableFuture.runAsync(replacement::poll).join();
        phase(id, "ALERT");
        emergencies.consume(id, new edu.campus.repair.common.dto.EmergencyModels.Result("REVIEW", "late"));
        phase(id, "ALERT");
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> action(id, 1, "claim", ""));
            var two = pool.submit(() -> action(id, 1, "claim", ""));
            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(action(id, 2, "review", "RESOLVED")).isEqualTo(200);
        phase(id, "RESOLVED");
        assertThat(register("next", null).get("id").asLong()).isNotEqualTo(id);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_sim_inbox", Integer.class)).isOne();
    }

    /** A failed registration cannot leave a dispatchable job or consume a quota slot. */
    @Test
    void emergencyRollbackAndOwnership() throws Exception {
        long ticket = createDispatchTicket();
        emergency("setup", "setup", 999999L).andExpect(status().isForbidden());
        db.update("UPDATE ticket SET reporter_id=301 WHERE id=?", ticket);
        emergency("wrong", "wrong", ticket).andExpect(status().isForbidden());
        db.update("UPDATE user_account SET status='DISABLED' WHERE id=302");
        emergency("disabled", "disabled", null).andExpect(status().isBadRequest());
        db.update("UPDATE user_account SET status='ACTIVE' WHERE id=302");
        transactions.executeWithoutResult(tx -> {
            var form = new edu.campus.repair.common.dto.ReportModels.Form(10L, null, "图书馆", "201",
                    "NORMAL", "现场描述", null, List.of(), null, false);
            emergencies.submit(100, "rollback",
                    new edu.campus.repair.common.dto.EmergencyModels.Submission("rollback", null, form, null));
            tx.setRollbackOnly();
        });
        poller.poll();
        assertThat(simulator.calls).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_case", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_job", Integer.class)).isOne();
    }

    /** A real duty permission grants access; notification delivery alone grants no claim. */
    @Test
    void emergencyDutyAndAccountScope() throws Exception {
        long id = register("one", null).get("id").asLong();
        poller.poll();
        var duty = new CurrentUser(301, "duty", "值班", List.of("WORKER"), List.of("emergency:handle"), false);
        var auth = authentication(new UsernamePasswordAuthenticationToken(duty, null,
                List.of(new SimpleGrantedAuthority("ROLE_WORKER"))));
        mvc.perform(get("/api/admin/emergencies").with(auth)).andExpect(status().isOk());
        mvc.perform(post("/api/admin/emergencies/{id}/claim", id).with(auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}")).andExpect(status().isOk());
        register("two", null);
        emergency("three", "three", null).andExpect(status().isTooManyRequests());
        db.update("INSERT INTO user_account(id,username,password_hash) VALUES(101,'other','unused')");
        mvc.perform(post("/api/emergencies").with(as(101, "REPORTER")).header("Idempotency-Key", "one")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"eventKey":"one","form":{"description":"现场描述","categoryId":10,"building":"图书馆",
                        "room":"201","priority":"NORMAL"}}
                        """)).andExpect(status().isAccepted());
        simulator.instant = simulator.instant.plusSeconds(60);
        emergency("three", "three", null).andExpect(status().isAccepted());
    }

    /** A historical ticket can be reviewed without silently enrolling it in automatic dispatch. */
    @Test
    void emergencyDoesNotEnrollOldTickets() throws Exception {
        prepareWorker(200, true, true, 1);
        long ticket = createDispatchTicket();
        db.update("DELETE FROM dispatch_job WHERE ticket_id=?", ticket);
        long id = register("old", ticket).get("id").asLong();
        assertThat(assign(ticket)).isEqualTo(409);
        simulator.result = null;
        poller.poll();
        assertThat(assign(ticket)).isEqualTo(409);
        assertThat(action(id, 1, "claim", "")).isEqualTo(200);
        assertThat(action(id, 2, "review", "HAZARD")).isEqualTo(200);
        delivery.runBatch();
        phase(id, "ALERT");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_job", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record", Integer.class)).isZero();
    }

    /** A late hazard response must not override the fallback or a subsequent human decision. */
    @Test
    void emergencyLateResultAndReviewEscalation() throws Exception {
        long id = register("late", null).get("id").asLong();
        var delayed = emergencies.simulate(id);
        simulator.instant = simulator.instant.plusSeconds(6);
        emergencies.consume(id, delayed);
        phase(id, "REVIEW");
        assertThat(action(id, 1, "claim", "")).isEqualTo(200);
        simulator.instant = simulator.instant.plusSeconds(30);
        poller.poll();
        assertThat(db.queryForObject("SELECT owner_id FROM emergency_case WHERE id=?", Long.class, id)).isEqualTo(302L);
        assertThat(action(id, 3, "claim", "")).isEqualTo(200);
        assertThat(action(id, 4, "review", "NORMAL")).isEqualTo(200);
        emergencies.consume(id, delayed);
        phase(id, "NORMAL");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_sim_inbox", Integer.class)).isEqualTo(2);
    }

    /** Create an ordinary control ticket through the public reporter endpoint. */
    private long createDispatchTicket() throws Exception {
        var payload = java.util.Map.of("description", "灯坏了", "categoryId", 10, "building", "图书馆",
                "room", "201", "priority", "NORMAL");
        byte[] result = mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(payload))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(result).at("/data/id").asLong();
    }
}

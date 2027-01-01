package edu.campus.repair.controller;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 在 H2 上执行报修合同和显式选择的性能、离线评测及 Python 回环专项。 */
class ReportControllerTest extends ReportControllerContract {
    /** 为普通报修合同和专项创建独立 H2 数据库。 */
    @DynamicPropertySource
    static void h2(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:mem:report;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE");
    }

    @Autowired
    private edu.campus.repair.service.RulePrefillService rules;

    /** 附件独立验收：1 MiB 上传、精确预览、他人不得绑定或删除、重复删除幂等。 */
    @Test
    void fileUploadAndOwnership() throws Exception {
        db.update("INSERT INTO user_account(id,username,password_hash) VALUES(101,'file-other','unused')");
        byte[] bytes = new byte[1024 * 1024];
        bytes[0] = -1;
        bytes[1] = -40;
        bytes[2] = -1;
        var part = new MockMultipartFile("file", "sample.jpg", "image/jpeg", bytes);
        var response = mvc.perform(multipart("/api/files").file(part).with(as(100, "REPORTER")))
                .andExpect(status().isCreated()).andReturn().getResponse();
        long id = json.readTree(response.getContentAsByteArray()).at("/data/id").asLong();
        assertThat(id).isPositive();
        assertThat(json.readTree(response.getContentAsByteArray()).at("/data/url").asText())
                .isEqualTo("/api/files/" + id);
        var read = mvc.perform(get("/api/files/" + id).with(as(100, "REPORTER")))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(read.getContentAsByteArray()).isEqualTo(bytes);
        assertThat(read.getHeader("ETag")).isNotBlank();
        assertThat(read.getHeader("Cache-Control")).isEqualTo("private, no-store");
        mvc.perform(get("/api/files/" + id).with(as(101, "REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/files/" + id).with(as(101, "REPORTER"))).andExpect(status().isForbidden());
        var form = java.util.Map.of("description", "灯不亮", "categoryId", 10, "building", "图书馆",
                "room", "201", "priority", "NORMAL", "fileIds", List.of(id));
        mvc.perform(post("/api/reports").with(as(101, "REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(form))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("ATTACHMENT_NOT_BINDABLE")));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT state FROM file_attachment WHERE id=?", String.class, id))
                .isEqualTo("TEMP");
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/api/files/" + id).with(as(100, "REPORTER"))).andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/files/" + id).with(as(100, "REPORTER"))).andExpect(status().isNotFound());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM file_attachment", Integer.class)).isZero();
    }

    /** 非白名单扩展名及 MIME/签名不匹配在写盘前拒绝。 */
    @Test
    void fileUploadRejectsDisallowedTypes() throws Exception {
        var invalid = List.of(
                new MockMultipartFile("file", "bad.exe",
                        "application/octet-stream", new byte[] {'M', 'Z'}),
                new MockMultipartFile("file", "bad.jpg",
                        "image/jpeg", new byte[] {'M', 'Z'}),
                new MockMultipartFile("file", "bad.jpg",
                        "image/png", new byte[] {-1, -40, -1}));
        for (var part : invalid) {
            mvc.perform(multipart("/api/files").file(part).with(as("REPORTER"))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM file_attachment", Integer.class)).isZero();
    }

    /** 受控本地模拟服务，逐次验证降级后仍能建单。 */
    @Test
    @org.junit.jupiter.api.Tag("special")
    void degrade() throws Exception {
        assertThat(System.getProperty("report.performance")).isEqualTo("true");
        verifyPrefill(20, true);
    }

    /** 每种建议结果都保留可编辑信息，降级后也能提交和落库。 */
    @Test
    void prefillFallbackPersistsEditableTicket() throws Exception {
        verifyPrefill(1, false);
    }

    /** 用回环服务核对成功、禁用、无效响应及超时，按所选范围记录 P95。 */
    private void verifyPrefill(int samples, boolean recordPerformance) throws Exception {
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
                for (int i = 1; i <= samples; i++) {
                    long start = System.nanoTime();
                    var suggestion = rules.suggest("图书馆3楼西侧灯不亮");
                    long ms = (System.nanoTime() - start) / 1000000;
                    times.add(ms);
                    assertThat(suggestion.get("source")).isEqualTo(scenario.equals("AI") ? "AI" : "RULE");
                    assertThat(suggestion.get("reason")).isEqualTo(scenario.equals("AI") ? null : scenario);
                    assertThat(suggestion.get("degraded")).isEqualTo(!scenario.equals("AI"));
                    assertThat(suggestion.get("categoryId")).isEqualTo("10");
                    assertThat(suggestion.get("building")).isEqualTo("图书馆");
                    suggestion.put("description", "图书馆3楼西侧灯不亮");
                    suggestion.put("room", "维修点 301");
                    mvc.perform(post("/api/reports").with(as("REPORTER")).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(suggestion))).andExpect(status().isCreated());
                    csv.append(scenario).append(',').append(i).append(',').append(ms).append(",201\n");
                }
                if (recordPerformance) {
                    times.sort(Long::compareTo);
                    assertThat(times.get(18)).isLessThanOrEqualTo(3000L);
                }
            }
            assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket WHERE category_id=10 AND room='维修点 301'",
                    Integer.class)).isEqualTo(samples * 4);
            if (recordPerformance) {
                String output = System.getProperty("report.performance.output", "target/report-performance.csv");
                java.nio.file.Files.writeString(java.nio.file.Path.of(output), csv);
            }
        } finally {
            server.stop(0);
            pool.shutdownNow();
            org.springframework.test.util.ReflectionTestUtils.setField(rules, "endpoint", "");
            org.springframework.test.util.ReflectionTestUtils.setField(rules, "token", "");
        }
    }

    /** Replay saved classifier outcomes with the real H2 dispatch and review services. */
    @Test
    @org.junit.jupiter.api.Tag("special")
    void emergencyModelReplay() throws Exception {
        assertThat(System.getProperty("emergency.model.replay")).isNotBlank();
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
    @org.junit.jupiter.api.Tag("special")
    void emergencyPythonAgent() throws Exception {
        assertThat(System.getProperty("emergency.classifier")).isEqualTo("python");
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

}

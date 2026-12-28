package edu.campus.repair.controller;

import edu.campus.repair.common.dto.EmergencyModels.Result;
import edu.campus.repair.common.dto.EmergencyModels.Signal;
import edu.campus.repair.common.dto.EmergencyModels.Simulator;
import edu.campus.repair.common.dto.ReportModels.Form;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.DispatchDelivery;
import edu.campus.repair.service.EmergencyPoller;
import edu.campus.repair.service.ReportService;
import edu.campus.repair.support.IsolatedTokenStoreConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Explicit, loopback-only browser fixture. Never packaged in the deployable application. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "server.address=127.0.0.1", "server.port=18763", "report.ai.url=",
        "report.storage=${test.pipeline.attachments:target/emergency-browser}",
        "spring.datasource.url=jdbc:h2:mem:browser;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "spring.sql.init.mode=always", "spring.flyway.enabled=false", "emergency.initial-ms=500",
        "emergency.claim-seconds=90", "emergency.review-seconds=180", "dispatch.scheduler.enabled=true",
        "emergency.poll-ms=500", "dispatch.scheduler.delay-ms=1000"})
@ActiveProfiles({"test", "emergency-simulation", "browser-fixture"})
@Import({IsolatedTokenStoreConfig.class, EmergencyBrowserTest.Fixtures.class, EmergencyBrowserTest.Controls.class})
@org.junit.jupiter.api.Tag("special")
class EmergencyBrowserTest {
    @Autowired
    private JdbcTemplate db;
    @Autowired
    private PasswordEncoder encoder;
    @Autowired
    private ReportService reports;
    @Autowired
    private DispatchDelivery delivery;

    @org.springframework.beans.factory.annotation.Value("${emergency.browser.stop-file:target/emergency-browser.stop}")
    private String stopFile;

    /** Deterministic examples are selected by the fixture category, never a client verdict. */
    static class BrowserClock implements Simulator {
        private final AtomicLong offset = new AtomicLong();

        /** Exercise the same consumer as the isolated server tests. */
        @Override
        public Result classify(Signal signal) {
            return switch ((int) signal.category()) {
                case 10 -> new Result("HAZARD", "模拟发现电气风险，请立即核查现场。");
                case 11 -> new Result("REVIEW", "照明异常，需人工核实是否存在危险。");
                case 12 -> new Result("INVALID", "");
                default -> throw new IllegalStateException("Simulated timeout");
            };
        }

        /** Timer acceleration never changes the system clock. */
        @Override
        public Instant now() {
            return Instant.now().plusSeconds(offset.get());
        }
    }

    /** Test-only dependencies. */
    @TestConfiguration
    static class Fixtures {
        /** Use a single logical clock for registration, display and takeover. */
        @Bean
        BrowserClock browserClock() {
            return new BrowserClock();
        }
    }

    /** Admin-only controls for the disposable in-memory database. */
    @RestController
    @org.springframework.context.annotation.Profile("browser-fixture & test & emergency-simulation")
    @RequiredArgsConstructor
    static class Controls {
        private final BrowserClock clock;
        private final EmergencyPoller poller;
        private final JdbcTemplate db;
        private final DispatchDelivery delivery;

        /** Trigger due timers, without acknowledging any message. */
        @PostMapping("/api/admin/simulation/advance")
        ApiResponse<?> advance() {
            clock.offset.addAndGet(90);
            poller.poll();
            return ApiResponse.ok(clock.now());
        }

        /** Complete at most one fixture assignment and consume the real queue. */
        @PostMapping("/api/admin/simulation/release")
        ApiResponse<?> release() {
            db.update("UPDATE ticket SET status='COMPLETED' WHERE assignee_id=200 AND status='ASSIGNED'");
            delivery.runBatch();
            return ApiResponse.ok(true);
        }
    }

    /** Create synthetic accounts and hold the context until the test driver finishes. */
    @Test
    void serve() throws Exception {
        org.assertj.core.api.Assertions.assertThat(Boolean.getBoolean("emergency.browser")).isTrue();
        try (var connection = db.getDataSource().getConnection()) {
            if (!connection.getMetaData().getURL().equals("jdbc:h2:mem:browser")) {
                throw new IllegalStateException("Expected isolated H2");
            }
        }
        String password = System.getenv("EMERGENCY_BROWSER_PASSWORD");
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Supply an ephemeral fixture password");
        }
        for (String role : List.of("REPORTER", "WORKER", "ADMIN")) {
            db.update("INSERT INTO `role`(code,name) SELECT ?,? WHERE NOT EXISTS (SELECT 1 FROM `role` WHERE code=?)",
                    role, role, role);
        }
        db.update("INSERT INTO permission(code,name) VALUES('emergency:handle','值班接管')");
        db.update("INSERT INTO role_permission(role_id,permission_id) SELECT r.id,p.id FROM `role` r,permission p"
                + " WHERE r.code='WORKER' AND p.code='emergency:handle'");
        for (int id : List.of(100, 200, 301, 302, 303)) {
            db.update("INSERT INTO user_account(id,username,password_hash,must_change_password) VALUES(?,?,?,FALSE)",
                    id, "demo" + id, encoder.encode(password));
            db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)",
                    id, "演练账号" + id, "2026000000" + id);
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM `role` WHERE code=?", id,
                    id == 100 ? "REPORTER" : id == 303 ? "ADMIN" : "WORKER");
        }
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
        db.update("INSERT INTO dispatch_worker_profile(worker_id,on_duty,max_load) VALUES(200,TRUE,1)");
        int id = 10;
        for (String name : List.of("电路故障", "照明故障", "管道漏水", "门窗损坏")) {
            db.update("INSERT INTO category(id,name) VALUES(?,?)", id, name);
            db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(200,?)", id++);
        }
        reports.create(100, new Form(11L, "A", "图书馆", "101", "NORMAL", "已安排的维修任务",
                null, List.of(), null, false), null);
        delivery.runBatch();
        System.out.println("EMERGENCY_BROWSER_READY");
        Path stop = Path.of(stopFile);
        for (int i = 0; i < 1800; i++) {
            if (Files.exists(stop)) {
                return;
            }
            Thread.sleep(1000L);
        }
        throw new IllegalStateException("浏览器驱动未在限定时间内发出停止信号");
    }
}

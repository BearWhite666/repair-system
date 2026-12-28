package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.service.DispatchDelivery;
import edu.campus.repair.service.TicketAcceptanceService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 在独立 H2 中验证报修人验收、返工及逾期补偿。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ticket_acceptance;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "app.dev-seed.enabled=false", "report.ai.url=", "dispatch.scheduler.enabled=false",
        "emergency.production.scheduler-enabled=false", "emergency.production.model-enabled=false",
        "emergency.production.external-data-authorized=false", "ticket.acceptance.scheduler-enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TicketAcceptanceTest.TimeConfiguration.class)
class TicketAcceptanceTest {
    private static final long TICKET = 1;
    private static final long REPORTER = 301;
    private static final long WORKER = 202;
    private static final Instant START = Instant.parse("2026-12-21T00:00:00Z");
    private static final Duration WINDOW = Duration.ofHours(360);
    private static final String API = "/api/tickets/{id}";
    private static final String CONFIRMED = "TICKET_CONFIRMED";
    private static final String AUTO_CONFIRMED = "TICKET_AUTO_CONFIRMED";
    private static final String REWORK = "TICKET_REWORK_REQUESTED";

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate db;
    @Autowired private ObjectMapper json;
    @Autowired private MutableClock time;
    @Autowired private TicketAcceptanceService acceptance;
    @Autowired private DispatchDelivery delivery;

    /** 提供可推进到毫秒边界的测试时钟。 */
    @TestConfiguration
    static class TimeConfiguration {
        /** 为工单状态机和查询链路提供同一时钟。 */
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    /** 在并发事务中读到同一测试时间。 */
    static class MutableClock extends Clock {
        private volatile Instant now = START;

        /** 返回 UTC 时区。 */
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        /** 按指定时区返回当前时间的快照。 */
        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        /** 返回本用例设定的时刻。 */
        @Override
        public Instant instant() {
            return now;
        }
    }

    /** 在独立数据源重建正式链路所需的账号、工单和原始派单记录。 */
    @BeforeEach
    void seed() {
        time.now = START;
        for (String table : List.of("emergency_case", "notification", "dispatch_event", "dispatch_record",
                "dispatch_job", "ticket_log", "ticket", "audit_log", "user_role", "user_account",
                "category", "user_building_option")) {
            db.update("DELETE FROM " + table);
        }
        db.update("""
                INSERT INTO user_account(id,username,password_hash,status) VALUES
                (101,'test-admin','unused','ACTIVE'),(202,'test-worker','unused','ACTIVE'),
                (301,'test-reporter','unused','ACTIVE'),(302,'test-other','unused','ACTIVE')
                """);
        for (var role : Map.of(101, "ADMIN", 202, "WORKER", 301, "REPORTER", 302, "REPORTER").entrySet()) {
            db.update("INSERT INTO `role`(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM `role` WHERE code=?)",
                    role.getValue(), role.getValue(), role.getValue());
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM `role` WHERE code=?",
                    role.getKey(), role.getValue());
        }
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,description,priority,
                    status,source,accepted,created_at,sla_deadline,assignee_id,version)
                VALUES(1,'ACCEPTANCE0000001',301,10,'A','图书馆','301','合成报修','NORMAL',
                    'ASSIGNED','NONE',TRUE,?,?,202,1)
                """, Timestamp.from(START), Timestamp.from(START.plus(Duration.ofDays(1))));
        db.update("""
                INSERT INTO dispatch_record(ticket_id,ticket_version,worker_id,mode,actor_id,rule_version,
                    score,reason,created_at,trace_id)
                VALUES(1,1,202,'MANUAL',101,'test',0,'原派单',?,'fixture')
                """, Timestamp.from(START));
    }

    /** 原报修人验收结单，重复提交不会重复写流转与审计。 */
    @Test
    void reporterConfirmsOnce() throws Exception {
        finish(1);
        mvc.perform(get(API, TICKET).with(as(REPORTER, "REPORTER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canConfirm").value(true))
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.repairCompletedAt").value(START.toString()))
                .andExpect(jsonPath("$.data.confirmationDueAt").value(START.plus(WINDOW).toString()));
        time.now = START.plusSeconds(10);
        command("confirm", REPORTER, "REPORTER", Map.of("version", 2))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("COMPLETED"));
        command("confirm", REPORTER, "REPORTER", Map.of("version", 2)).andExpect(status().isConflict());
        assertClosed("MANUAL", CONFIRMED);
        mvc.perform(get(API, TICKET).with(as(REPORTER, "REPORTER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canConfirm").value(false))
                .andExpect(jsonPath("$.data.confirmedAt").value(time.now.toString()))
                .andExpect(jsonPath("$.data.confirmationMethod").value("MANUAL"));
        mvc.perform(get(API + "/timeline", TICKET).with(as(REPORTER, "REPORTER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[1].action").value(CONFIRMED));
        assertThat(db.queryForObject("SELECT actor_id FROM ticket_log WHERE ticket_id=? AND action=?",
                Long.class, TICKET, CONFIRMED)).isEqualTo(REPORTER);
        assertThat(db.queryForList("SELECT receiver_user_id FROM dispatch_event WHERE event_type=?",
                Long.class, CONFIRMED)).containsExactly(WORKER);
    }

    /** 其他报修人、受派维修工和无归属的管理员均无权验收或返工。 */
    @Test
    void outsidersCannotMutateAcceptance() throws Exception {
        finish(1);
        for (var actor : Map.of(302L, "REPORTER", WORKER, "WORKER", 101L, "ADMIN").entrySet()) {
            command("confirm", actor.getKey(), actor.getValue(), Map.of("version", 2))
                    .andExpect(status().isForbidden());
            command("rework", actor.getKey(), actor.getValue(), Map.of("version", 2, "reason", "灯仍然不亮"))
                    .andExpect(status().isForbidden());
        }
        assertThat(state()).isEqualTo("PENDING_CONFIRM");
        assertThat(eventCount(CONFIRMED) + eventCount(REWORK)).isZero();
    }

    /** 返工须说明原因，保留原受派人，重修后重新计算完整验收窗口。 */
    @Test
    void reworkReturnsToOriginalWorkerAndRestartsClock() throws Exception {
        finish(1);
        command("rework", REPORTER, "REPORTER", Map.of("version", 2, "reason", "  "))
                .andExpect(status().isBadRequest());
        command("rework", REPORTER, "REPORTER", Map.of("version", 2, "reason", "灯".repeat(501)))
                .andExpect(status().isBadRequest());
        time.now = START.plus(Duration.ofDays(2));
        command("rework", REPORTER, "REPORTER", Map.of("version", 2, "reason", "  灯仍然不亮  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PROCESSING"));
        command("rework", REPORTER, "REPORTER", Map.of("version", 2, "reason", "灯仍然不亮"))
                .andExpect(status().isConflict());
        assertThat(ticketTime("confirmation_due_at")).isNull();
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, TICKET))
                .isEqualTo(WORKER);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_record WHERE ticket_id=?", Integer.class, TICKET))
                .isEqualTo(1);
        assertThat(db.queryForObject("SELECT remark FROM ticket_log WHERE ticket_id=? AND action=?",
                String.class, TICKET, REWORK)).isEqualTo("灯仍然不亮");
        assertThat(eventCount(REWORK)).isEqualTo(1);
        assertThat(auditCount(REWORK)).isEqualTo(1);
        delivery.runBatch();
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM notification WHERE ticket_id=? AND receiver_user_id=? AND event_type=?
                """, Integer.class, TICKET, WORKER, REWORK)).isEqualTo(1);

        finish(3);
        Instant renewedDue = time.now.plus(WINDOW);
        assertThat(ticketTime("confirmation_due_at")).isEqualTo(renewedDue);
        command("confirm", REPORTER, "REPORTER", Map.of("version", 2)).andExpect(status().isConflict());
        time.now = START.plus(WINDOW);
        assertThat(acceptance.confirmExpired()).isZero();
        assertThat(state()).isEqualTo("PENDING_CONFIRM");
        time.now = renewedDue;
        assertThat(acceptance.confirmExpired()).isEqualTo(1);
        assertClosed("AUTO", AUTO_CONFIRMED);
    }

    /** 到期前一毫秒不结单，到期整点只自动结单一次。 */
    @Test
    void batchHonorsExactDeadlineAndIsIdempotent() throws Exception {
        finish(1);
        Instant due = START.plus(WINDOW);
        time.now = due.minusMillis(1);
        assertThat(acceptance.confirmExpired()).isZero();
        assertThat(state()).isEqualTo("PENDING_CONFIRM");
        time.now = due;
        assertThat(acceptance.confirmExpired()).isEqualTo(1);
        assertThat(acceptance.confirmExpired()).isZero();
        assertClosed("AUTO", AUTO_CONFIRMED);
        assertThat(db.queryForObject("SELECT actor_role FROM ticket_log WHERE ticket_id=? AND action=?",
                String.class, TICKET, AUTO_CONFIRMED)).isEqualTo("SYSTEM");
        assertThat(db.queryForObject("SELECT actor_user_id FROM audit_log WHERE resource_type='TICKET' AND resource_id=? AND action=?",
                Long.class, TICKET, AUTO_CONFIRMED)).isZero();
        assertThat(db.queryForList("SELECT receiver_user_id FROM dispatch_event WHERE event_type=?",
                Long.class, AUTO_CONFIRMED)).containsExactlyInAnyOrder(WORKER, REPORTER);
    }

    /** 险情各未结阶段不暂停倒计时，到期只完成工单并保存原事件。 */
    @ParameterizedTest
    @ValueSource(strings = {"ROUTING", "REVIEW", "ALERT"})
    void activeProductionHazardContinuesAfterAutomaticAcceptance(String phase) throws Exception {
        finish(1);
        db.update("""
                INSERT INTO emergency_case(ticket_id,reporter,active_key,active_ticket,phase,summary,created_at,
                    workflow_mode,duty_state)
                VALUES(1,301,'TEST-HAZARD',1,?,'测试险情',?,'PRODUCTION','ROUTING')
                """, phase, Timestamp.from(START));
        var original = db.queryForMap("SELECT * FROM emergency_case WHERE active_ticket=?", TICKET);
        var deadline = START.plus(WINDOW);
        time.now = deadline.minusMillis(1);
        assertThat(acceptance.confirmExpired()).isZero();
        assertThat(state()).isEqualTo("PENDING_CONFIRM");
        mvc.perform(get(API, TICKET).with(as(REPORTER, "REPORTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confirmationPaused").value(false))
                .andExpect(jsonPath("$.data.confirmationDueAt").value(deadline.toString()))
                .andExpect(jsonPath("$.data.emergencyPhase").value(phase));
        time.now = deadline;
        assertThat(acceptance.confirmExpired()).isEqualTo(1);
        assertThat(acceptance.confirmExpired()).isZero();
        assertClosed("AUTO", AUTO_CONFIRMED);
        assertThat(ticketTime("confirmation_due_at")).isEqualTo(deadline);
        assertThat(db.queryForMap("SELECT * FROM emergency_case WHERE active_ticket=?", TICKET)).isEqualTo(original);
        assertThat(db.queryForList("SELECT receiver_user_id FROM dispatch_event WHERE event_type=?",
                Long.class, AUTO_CONFIRMED)).containsExactlyInAnyOrder(WORKER, REPORTER);
        mvc.perform(get(API, TICKET).with(as(REPORTER, "REPORTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.emergencyPhase").value(phase));
    }

    /** 同一版本的确认与返工并发时，只有一个请求持久化。 */
    @Test
    void conflictingConcurrentCommandsHaveOneWinner() throws Exception {
        finish(1);
        var results = concurrently(
                () -> command("confirm", REPORTER, "REPORTER", Map.of("version", 2))
                        .andReturn().getResponse().getStatus(),
                () -> command("rework", REPORTER, "REPORTER", Map.of("version", 2, "reason", "灯仍然不亮"))
                        .andReturn().getResponse().getStatus());
        assertThat(results).containsExactlyInAnyOrder(200, 409);
        assertThat(state()).isEqualTo(results.get(0) == 200 ? "COMPLETED" : "PROCESSING");
        assertThat(eventCount(CONFIRMED) + eventCount(REWORK)).isEqualTo(1);
        assertThat(auditCount(CONFIRMED) + auditCount(REWORK)).isEqualTo(1);
    }

    /** 在到期时并发提交手动确认与自动扫描，最终方式与唯一写入者一致。 */
    @Test
    void manualAndAutomaticConfirmationHaveOneWinner() throws Exception {
        finish(1);
        time.now = START.plus(WINDOW);
        var results = concurrently(
                () -> command("confirm", REPORTER, "REPORTER", Map.of("version", 2))
                        .andReturn().getResponse().getStatus(),
                acceptance::confirmExpired);
        assertThat(results.get(0)).isIn(200, 409);
        boolean manualWon = results.get(0) == 200;
        assertThat(results.get(1)).isEqualTo(manualWon ? 0 : 1);
        assertClosed(manualWon ? "MANUAL" : "AUTO", manualWon ? CONFIRMED : AUTO_CONFIRMED);
        String unusedAction = manualWon ? AUTO_CONFIRMED : CONFIRMED;
        assertThat(eventCount(unusedAction)).isZero();
        assertThat(auditCount(unusedAction)).isZero();
        assertThat(db.queryForObject("SELECT version FROM ticket WHERE id=?", Integer.class, TICKET)).isEqualTo(3);
    }

    /** 到期时自动扫描和返工竞争，只有胜者写入状态、审计及通知。 */
    @Test
    void reworkAndAutomaticConfirmationHaveOneWinner() throws Exception {
        finish(1);
        time.now = START.plus(WINDOW);
        var results = concurrently(
                () -> command("rework", REPORTER, "REPORTER", Map.of("version", 2, "reason", "灯仍然不亮"))
                        .andReturn().getResponse().getStatus(),
                acceptance::confirmExpired);
        assertThat(results.get(0)).isIn(200, 409);
        boolean reworkWon = results.get(0) == 200;
        assertThat(results.get(1)).isEqualTo(reworkWon ? 0 : 1);
        assertThat(eventCount(REWORK) + eventCount(AUTO_CONFIRMED)).isEqualTo(1);
        assertThat(auditCount(REWORK) + auditCount(AUTO_CONFIRMED)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT version FROM ticket WHERE id=?", Integer.class, TICKET)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, TICKET)).isEqualTo(WORKER);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE ticket_id=? AND event_type=?",
                Integer.class, TICKET, REWORK)).isEqualTo(reworkWon ? 1 : 0);
        if (reworkWon) {
            assertThat(state()).isEqualTo("PROCESSING");
            assertThat(ticketTime("confirmation_due_at")).isNull();
            assertThat(ticketTime("completed_at")).isNull();
        } else {
            assertClosed("AUTO", AUTO_CONFIRMED);
        }
    }

    /** 两个调度器同时补扫同一到期记录也只写一份终态审计。 */
    @Test
    void parallelAutomaticScansHaveOneWinner() throws Exception {
        finish(1);
        time.now = START.plus(WINDOW).plusSeconds(1);
        assertThat(concurrently(acceptance::confirmExpired, acceptance::confirmExpired))
                .containsExactlyInAnyOrder(0, 1);
        assertClosed("AUTO", AUTO_CONFIRMED);
        assertThat(db.queryForObject("SELECT version FROM ticket WHERE id=?", Integer.class, TICKET)).isEqualTo(3);
    }

    /** 等两条独立执行路径就绪后同时放行，按提交顺序返回结果。 */
    private static List<Integer> concurrently(Callable<Integer> first, Callable<Integer> second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            var firstResult = pool.submit(() -> {
                ready.countDown();
                start.await();
                return first.call();
            });
            var secondResult = pool.submit(() -> {
                ready.countDown();
                start.await();
                return second.call();
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return List.of(firstResult.get(10, TimeUnit.SECONDS), secondResult.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    /** 走实际受派维修工的完成 API 建立验收窗口。 */
    private void finish(int version) throws Exception {
        mvc.perform(post("/api/worker/tasks/{id}/complete", TICKET).with(as(WORKER, "WORKER"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("version", version))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING_CONFIRM"));
    }

    /** 发起同一工单的状态变更请求。 */
    private ResultActions command(String action, long user, String role, Map<String, Object> body) throws Exception {
        return mvc.perform(post(API + "/" + action, TICKET).with(as(user, role))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)));
    }

    /** 按指定角色构造隔离测试的安全上下文。 */
    private static RequestPostProcessor as(long id, String role) {
        var user = new CurrentUser(id, "acceptance-test", "验收测试", List.of(role), List.of(), false);
        return authentication(new UsernamePasswordAuthenticationToken(user, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /** 查询已提交的工单状态。 */
    private String state() {
        return db.queryForObject("SELECT status FROM ticket WHERE id=?", String.class, TICKET);
    }

    /** 将指定的工单时间字段转换为同一时钟使用的 Instant。 */
    private Instant ticketTime(String column) {
        var value = db.queryForObject("SELECT " + column + " FROM ticket WHERE id=?", Timestamp.class, TICKET);
        return value == null ? null : value.toInstant();
    }

    /** 查询指定工单流转事件的写入次数。 */
    private int eventCount(String action) {
        return db.queryForObject("SELECT COUNT(*) FROM ticket_log WHERE ticket_id=? AND action=?",
                Integer.class, TICKET, action);
    }

    /** 查询指定工单审计记录的写入次数。 */
    private int auditCount(String action) {
        return db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE resource_type='TICKET' AND resource_id=? AND action=?",
                Integer.class, TICKET, action);
    }

    /** 确认关闭方式、结单时间与两份持久记录一致。 */
    private void assertClosed(String method, String action) {
        assertThat(state()).isEqualTo("COMPLETED");
        assertThat(db.queryForObject("SELECT confirmation_method FROM ticket WHERE id=?", String.class, TICKET))
                .isEqualTo(method);
        assertThat(ticketTime("completed_at")).isEqualTo(time.now);
        assertThat(eventCount(action)).isEqualTo(1);
        assertThat(auditCount(action)).isEqualTo(1);
    }
}

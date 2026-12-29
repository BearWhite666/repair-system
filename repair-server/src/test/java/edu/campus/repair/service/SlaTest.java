package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.mapper.SlaMapper;
import edu.campus.repair.service.SlaService.PolicyUpdate;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 仅使用隔离 H2 和可控时钟，覆盖超时快照、调度资格及权限维持。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sla_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "report.storage=target/sla-test", "report.ai.url=", "app.dev-seed.enabled=false",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.flyway.enabled=false",
        "spring.data.redis.url=redis://127.0.0.1:1/0", "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1", "spring.data.redis.database=0",
        "spring.rabbitmq.addresses=127.0.0.1:1", "notification.delivery.mode=DIRECT",
        "dispatch.scheduler.enabled=false", "emergency.production.scheduler-enabled=false",
        "ticket.acceptance.scheduler-enabled=false", "repair.sla.scheduler-enabled=false"
})
@ActiveProfiles("test")
@Import(SlaTest.TimeModule.class)
class SlaTest {
    private static final Instant START = Instant.parse("2026-12-28T12:00:00Z");
    private static final CurrentUser ADMIN = user(101, "ADMIN");
    private static final CurrentUser OWNER = user(201, "WORKER");
    private static final CurrentUser TARGET = user(202, "WORKER");

    @Autowired private SlaService service;
    @Autowired private SlaMapper mapper;
    @Autowired private SlaPoller poller;
    @Autowired private DispatchService dispatch;
    @Autowired private NotificationDeliveryService delivery;
    @Autowired private NotificationFeedService feed;
    @Autowired private JdbcTemplate db;
    @Autowired private TestClock time;

    /** 注入与既有正式流程兼容的测试时钟。 */
    @TestConfiguration
    static class TimeModule {
        /** 允许精确推进到超时毫秒边界。 */
        @Bean
        @Primary
        TestClock slaClock() {
            return new TestClock();
        }
    }

    /** 注入的可变时钟只影响本隔离测试。 */
    static class TestClock extends Clock {
        private volatile Instant current = START;

        /** 以 UTC 与库字段进行比较。 */
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        /** 对指定时区保留同一个时间点。 */
        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(current, zone);
        }

        /** 取场景显式指定的时刻。 */
        @Override
        public Instant instant() {
            return current;
        }
    }

    /** 每个场景在隔离内存库重置完全独立的合成账号和调度资料。 */
    @BeforeEach
    void seed() {
        time.current = START;
        for (String table : List.of("notification_change", "notification_feed_state", "notification", "dispatch_event",
                "dispatch_record", "ticket_sla_escalation", "dispatch_job",
                "ticket_log", "ticket", "audit_log", "dispatch_worker_skill", "dispatch_worker_profile",
                "user_profile", "user_role", "user_account", "category", "user_building_option")) {
            db.update("DELETE FROM " + table);
        }
        db.update("UPDATE ticket_sla_policy SET auto_reassign=FALSE,effective_from=NULL,version=0 WHERE id=1");
        for (var entry : Map.of(101L, "ADMIN", 201L, "WORKER", 202L, "WORKER", 301L, "REPORTER").entrySet()) {
            var id = entry.getKey();
            var role = entry.getValue();
            db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(?,?,?,'ACTIVE')",
                    id, "sla-" + id, "unused");
            db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)",
                    id, "合成" + id, Long.toString(20269121000000L + id));
            db.update("INSERT INTO role(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM role WHERE code=?)",
                    role, role, role);
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?", id, role);
        }
        db.update("INSERT INTO category(id,name) VALUES(10,'时限检查')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','教学楼')");
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(201,10,TRUE),(202,1,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(201,10),(202,10)");
    }

    /** 截止当刻扫描记一次，较早一毫秒、验收和终态均不动。 */
    @Test
    void marksExactlyOnceAtDeadlineAndSkipsClosedOrAwaitingConfirmation() {
        Instant deadline = START.plusSeconds(1);
        ticket(1, "ASSIGNED", 201L, deadline, START);
        ticket(2, "PENDING_CONFIRM", 201L, deadline, START);
        ticket(3, "COMPLETED", 201L, deadline, START);
        ticket(4, "PENDING", null, deadline, null);
        ticket(5, "NEEDS_DISPATCH", null, deadline, null);
        ticket(6, "PROCESSING", 201L, deadline, START);
        ticket(7, "IN_PROGRESS", 201L, deadline, START);
        time.current = deadline.minusMillis(1);
        poller.runBatch();
        assertThat(count("ticket_sla_escalation")).isZero();
        time.current = deadline;
        poller.runBatch();
        poller.runBatch();
        assertThat(count("ticket_sla_escalation")).isEqualTo(5);
        assertThat(db.queryForList("SELECT id FROM ticket WHERE overdue=TRUE ORDER BY id", Long.class))
                .containsExactly(1L, 4L, 5L, 6L, 7L);
        assertThat(events(1, "SLA_OVERDUE")).containsExactly(101L, 201L);
        assertThat(events(4, "SLA_OVERDUE")).containsExactly(101L);
        assertThat(events(2, "SLA_OVERDUE")).isEmpty();
        assertThat(mapper.summary(1).reasonCode()).isEqualTo("POLICY_DISABLED");
        assertThat(count("dispatch_record")).isEqualTo(5);
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM ticket_log WHERE action='OVERDUE' AND actor_role='SYSTEM' AND actor_id IS NULL
                """, Integer.class)).isEqualTo(5);
    }

    /** 老工单只提醒，新工单改给合格非原人，旧维修工通知不再暴露工单标题或深链。 */
    @Test
    void reassignsAfterActivationAndTakesAwayOldNoticeScope() {
        ticket(1, "ASSIGNED", 201L, START.minusMillis(1), START.minusSeconds(60));
        ticket(2, "ASSIGNED", 201L, START, START.minusSeconds(30));
        var result = service.updateSettings(ADMIN, new PolicyUpdate(true, 0));
        assertThat(result.effectiveFrom()).isEqualTo(START);
        time.current = START.plusSeconds(1);
        assertThat(service.updateSettings(ADMIN, new PolicyUpdate(true, 0))).isEqualTo(result);
        poller.runBatch();
        assertThat(owner(1)).isEqualTo(201L);
        assertThat(owner(2)).isEqualTo(202L);
        assertThat(mapper.summary(1).reasonCode()).isEqualTo("BEFORE_POLICY_EFFECTIVE");
        assertThat(mapper.summary(2).decision()).isEqualTo("REASSIGNED");
        assertThat(events(2, "TASK_REASSIGNED_AWAY")).containsExactly(201L);
        assertThat(events(2, "DISPATCH_ASSIGNED")).containsExactly(202L);
        assertThat(dispatch.history().get(0)).containsEntry("source", "SLA_REASSIGNMENT").containsEntry("mode", "AUTO");
        delivery.directBatch();
        assertThat(feed.feed(OWNER, 25, null).items()).anySatisfy(notice -> {
            assertThat(notice.type()).isEqualTo("TASK_REASSIGNED_AWAY");
            assertThat(notice.targetKind()).isEqualTo("NONE");
            assertThat(notice.ticketId()).isNull();
            assertThat(notice.title()).isNull();
        });
        assertThat(feed.feed(ADMIN, 25, null).items()).anySatisfy(notice -> {
            assertThat(notice.type()).isEqualTo("SLA_OVERDUE");
            assertThat(notice.ticketId()).isEqualTo("2");
            assertThat(notice.targetKind()).isEqualTo("ADMIN_TICKET");
        });
        assertThat(feed.feed(TARGET, 25, null).items()).anySatisfy(notice -> {
            assertThat(notice.type()).isEqualTo("DISPATCH_ASSIGNED");
            assertThat(notice.targetKind()).isEqualTo("WORKER_TASK");
        });
    }

    /** 无合格人选时不丢现任，后续容量开放不会触发对这一工单的重复改派。 */
    @Test
    void noCandidateIsFinalAndOnlyAdminGetsFailureReason() {
        service.updateSettings(ADMIN, new PolicyUpdate(true, 0));
        db.update("UPDATE dispatch_worker_profile SET on_duty=FALSE WHERE worker_id=202");
        ticket(1, "ASSIGNED", 201L, START, START.minusSeconds(5));
        poller.runBatch();
        db.update("UPDATE dispatch_worker_profile SET on_duty=TRUE WHERE worker_id=202");
        poller.runBatch();
        assertThat(owner(1)).isEqualTo(201L);
        assertThat(mapper.summary(1).decision()).isEqualTo("NO_CANDIDATE");
        assertThat(events(1, "SLA_NO_CANDIDATE")).containsExactly(101L);
        assertThat(events(1, "SLA_OVERDUE")).containsExactly(101L, 201L);
    }

    /** 先完成或再改派的在办快照不可被旧决策改写，刚接手工单也不被立刻撤回。 */
    @Test
    void finishedOrRecentlyAssignedTicketsDoNotMove() {
        service.updateSettings(ADMIN, new PolicyUpdate(true, 0));
        ticket(1, "ASSIGNED", 201L, START, START.minusSeconds(10));
        ticket(2, "ASSIGNED", 201L, START, START);
        ticket(3, "ASSIGNED", 201L, START, START.minusSeconds(10));
        service.markDue(1, START);
        db.update("UPDATE ticket SET status='PENDING_CONFIRM',version=2 WHERE id=1");
        service.markDue(3, START);
        db.update("UPDATE ticket SET assignee_id=202,version=2 WHERE id=3");
        poller.runBatch();
        assertThat(mapper.summary(1).reasonCode()).isEqualTo("TICKET_CHANGED");
        assertThat(mapper.summary(2).reasonCode()).isEqualTo("ASSIGNED_AFTER_DEADLINE");
        assertThat(mapper.summary(3).reasonCode()).isEqualTo("TICKET_CHANGED");
        assertThat(events(3, "TASK_REASSIGNED_AWAY")).isEmpty();
    }

    /** 开关持久授权和版本；拒绝普通维修角色，不允许将旧启用批次延续到新轮次。 */
    @Test
    void policyCannotBeChangedByWorkerAndInvalidatesPendingDecisions() {
        assertThatThrownBy(() -> service.updateSettings(OWNER, new PolicyUpdate(true, 0)))
                .isInstanceOf(BizException.class);
        service.updateSettings(ADMIN, new PolicyUpdate(true, 0));
        ticket(1, "ASSIGNED", 201L, START, START.minusSeconds(10));
        service.markDue(1, START);
        assertThat(mapper.summary(1).decision()).isEqualTo("PENDING");
        assertThatThrownBy(() -> service.updateSettings(ADMIN, new PolicyUpdate(false, 0)))
                .isInstanceOf(BizException.class);
        service.updateSettings(ADMIN, new PolicyUpdate(false, 1));
        time.current = START.plusMillis(1);
        service.updateSettings(ADMIN, new PolicyUpdate(true, 2));
        poller.runBatch();
        assertThat(owner(1)).isEqualTo(201L);
        assertThat(mapper.summary(1).reasonCode()).isEqualTo("POLICY_CHANGED");
    }

    /** 并发扫描使用独立事务争同一工单锁，台账与每个收件人均只出现一次。 */
    @Test
    void competingScansOnlyMarkOnce() throws Exception {
        ticket(1, "ASSIGNED", 201L, START, START.minusSeconds(10));
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> concurrentMark(ready, go));
            var second = pool.submit(() -> concurrentMark(ready, go));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("ticket_sla_escalation")).isEqualTo(1);
        assertThat(events(1, "SLA_OVERDUE")).containsExactly(101L, 201L);
        assertThat(count("ticket_log")).isEqualTo(1);
    }

    /** 任一通知写入失败会回滚超时标记、台账和此前通知；解除冲突后可补偿。 */
    @Test
    void partialOutboxFailureRollsBackAndRecovers() {
        ticket(1, "ASSIGNED", 201L, START, START.minusSeconds(10));
        db.update("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,available_at,created_at)
                VALUES ('sla:overdue:1',201,1,'SLA_OVERDUE','READY',?,?)
                """, Timestamp.from(START), Timestamp.from(START));
        assertThatThrownBy(() -> service.markDue(1, START))
                .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        assertThat(db.queryForObject("SELECT overdue FROM ticket WHERE id=1", Boolean.class)).isFalse();
        assertThat(count("ticket_sla_escalation")).isZero();
        assertThat(count("ticket_log")).isZero();
        assertThat(events(1, "SLA_OVERDUE")).containsExactly(201L);
        db.update("DELETE FROM dispatch_event WHERE event_key='sla:overdue:1' AND receiver_user_id=201");
        poller.runBatch();
        assertThat(count("ticket_sla_escalation")).isEqualTo(1);
        assertThat(events(1, "SLA_OVERDUE")).containsExactly(101L, 201L);
    }

    /** 两票共享一个候选额度，失败者保留原负责人，并可完成未落终态的决策。 */
    @Test
    void competingTicketsDoNotOverbookCandidate() throws Exception {
        service.updateSettings(ADMIN, new PolicyUpdate(true, 0));
        ticket(1, "ASSIGNED", 201L, START, START.minusSeconds(10));
        ticket(2, "ASSIGNED", 201L, START, START.minusSeconds(20));
        service.markDue(1, START);
        service.markDue(2, START);
        var go = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> concurrentDecide(1, go));
            var second = pool.submit(() -> concurrentDecide(2, go));
            go.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        poller.runBatch();
        assertThat(List.of(owner(1), owner(2))).containsExactlyInAnyOrder(201L, 202L);
        assertThat(List.of(mapper.summary(1).decision(), mapper.summary(2).decision()))
                .containsExactlyInAnyOrder("REASSIGNED", "NO_CANDIDATE");
    }

    /** 调度冻结只产生原超时提醒；既有调度与活动处理不被自动撤销。 */
    @Test
    void aHeldTicketStaysWithItsOwner() {
        service.updateSettings(ADMIN, new PolicyUpdate(true, 0));
        ticket(1, "ASSIGNED", 201L, START, START.minusSeconds(10));
        db.update("INSERT INTO dispatch_job(ticket_id,state,available_at) VALUES(1,'HOLD',?)", Timestamp.from(START));
        poller.runBatch();
        assertThat(owner(1)).isEqualTo(201L);
        assertThat(mapper.summary(1).reasonCode()).isEqualTo("COORDINATION_ACTIVE");
        assertThat(db.queryForObject("SELECT state FROM dispatch_job WHERE ticket_id=1", String.class)).isEqualTo("HOLD");
    }

    /** 两次事务争同一候选，可允许暂时并发冲突，但不能吞掉其他异常。 */
    private Void concurrentDecide(long id, CountDownLatch go) throws InterruptedException {
        if (!go.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("并发等待超时");
        }
        try {
            service.decide(id, START);
        } catch (BizException ex) {
            assertThat(ex.code()).isEqualTo(edu.campus.repair.common.response.BizCode.CONFLICT);
        }
        return null;
    }

    /** 两个线程同时竞争可复查的独立事务。 */
    private Void concurrentMark(CountDownLatch ready, CountDownLatch go) throws InterruptedException {
        ready.countDown();
        if (!go.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("并发等待超时");
        }
        service.markDue(1, START);
        return null;
    }

    /** 创建合成工单和真实匹配的派单记录，不借用现有业务数据。 */
    private void ticket(long id, String state, Long assignee, Instant deadline, Instant assignedAt) {
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,description,
                    priority,status,source,accepted,created_at,sla_deadline,assignee_id,version)
                VALUES (?, ?,301,10,'A','教学楼','101','合成报修','合成故障','NORMAL',?,'NONE',FALSE,?,?,?,1)
                """, id, String.format(java.util.Locale.ROOT, "ST%015d", id), state,
                Timestamp.from(deadline.minusSeconds(86400)), Timestamp.from(deadline), assignee);
        if (assignedAt != null) {
            db.update("""
                    INSERT INTO dispatch_record(ticket_id,ticket_version,worker_id,mode,actor_id,rule_version,score,
                        reason,created_at,trace_id)
                    VALUES (?,1,?,'MANUAL',101,'v1',1,'初次派单',?,'test-sla')
                    """, id, assignee, Timestamp.from(assignedAt));
        }
    }

    /** 读取实际负责人与 UI 显示独立。 */
    private Long owner(long id) {
        return db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?", Long.class, id);
    }

    /** 用既有发件箱作为通知应答证据，避免外部网络调用。 */
    private List<Long> events(long id, String type) {
        return db.queryForList("SELECT receiver_user_id FROM dispatch_event WHERE ticket_id=? AND event_type=?"
                + " ORDER BY receiver_user_id", Long.class, id, type);
    }

    /** 测试代码只查询固定表名，不接受外部输入。 */
    private int count(String table) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    /** 构造与隔离库中实存角色一致的合成用户。 */
    private static CurrentUser user(long id, String role) {
        return new CurrentUser(id, "sla-" + id, "合成", List.of(role), List.of(), false);
    }
}

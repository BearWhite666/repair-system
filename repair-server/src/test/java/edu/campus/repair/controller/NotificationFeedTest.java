package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.NotificationDeliveryModels.Envelope;
import edu.campus.repair.service.NotificationDeliveryService;
import edu.campus.repair.service.NotificationFeedService;
import edu.campus.repair.service.EmergencyNoticeQueue;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 在独立 H2 通过真实 Spring 事务和 HTTP 测试通知版本、深链权限及投递恢复。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:notification_feed;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "app.dev-seed.enabled=false", "report.ai.url=", "dispatch.scheduler.enabled=false",
        "emergency.production.scheduler-enabled=false", "ticket.acceptance.scheduler-enabled=false",
        "notification.delivery.mode=DIRECT"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(NotificationFeedTest.TimeConfiguration.class)
class NotificationFeedTest {
    private static final Instant START = Instant.parse("2026-12-27T00:00:00Z");
    private static final String API = "/api/notifications";
    private static final long WORKER = 202;
    private static final long OTHER = 203;
    private static final String ASSIGNED = "DISPATCH_ASSIGNED";

    @Autowired private JdbcTemplate db;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private NotificationDeliveryService delivery;
    @Autowired private NotificationFeedService feed;
    @Autowired private EmergencyNoticeQueue emergencyNotices;
    @Autowired private ProductionEmergencyMapper emergencies;
    @Autowired private TransactionTemplate transactions;
    @Autowired private MutableClock time;

    /** 隔离用时钟准确推进租约、留存和签发快照。 */
    @TestConfiguration
    static class TimeConfiguration {
        /** 与业务及游标签发共用一个测试时钟。 */
        @Bean
        @Primary
        MutableClock notificationClock() {
            return new MutableClock();
        }
    }

    /** 可跨并发事务读取的测试时钟。 */
    static class MutableClock extends Clock {
        private volatile Instant now = START;

        /** 通知时间以 UTC 表示。 */
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        /** 仅转换时区，不改变测试指定的绝对时刻。 */
        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        /** 取当前测试时刻。 */
        @Override
        public Instant instant() {
            return now;
        }
    }

    /** 清理隔离库数据，准备两个维修工和两个不同状态工单。 */
    @BeforeEach
    void seed() {
        time.now = START;
        for (String table : List.of("notification_change", "notification_feed_state", "notification", "dispatch_event",
                "emergency_case", "ticket_collaborator", "ticket", "category", "user_building_option",
                "audit_log", "user_role", "user_profile", "user_account")) {
            db.update("DELETE FROM " + table);
        }
        db.update("""
                INSERT INTO user_account(id,username,password_hash,status) VALUES
                (101,'test-admin','unused','ACTIVE'),(202,'test-worker','unused','ACTIVE'),
                (203,'test-other','unused','ACTIVE'),(301,'test-reporter','unused','ACTIVE')
                """);
        for (var role : Map.of(101, "ADMIN", 202, "WORKER", 203, "WORKER", 301, "REPORTER").entrySet()) {
            db.update("INSERT INTO role(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM role WHERE code=?)",
                    role.getValue(), role.getValue(), role.getValue());
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?",
                    role.getKey(), role.getValue());
            db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)",
                    role.getKey(), "test-" + role.getKey(), "employee-" + role.getKey());
        }
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,
                    description,priority,status,source,accepted,created_at,sla_deadline,assignee_id,version)
                VALUES (1,'NOTICE00000000001',301,10,'A','图书馆','301','维修标题','合成内容','NORMAL',
                    'ASSIGNED','NONE',TRUE,?,?,202,1),
                    (2,'NOTICE00000000002',301,10,'A','图书馆','301','待派标题','合成内容','NORMAL',
                    'PENDING','NONE',TRUE,?,?,NULL,0)
                """, now(), now(), now(), now());
    }

    /** AC：本人页签发明确水位，点击后新到的一条不被批量清除。 */
    @Test
    void readAllSnapshotDoesNotSwallowNewerNotice() throws Exception {
        for (int i = 1; i < 4; i++) {
            ready("legacy:" + i, WORKER, ASSIGNED);
        }
        delivery.directBatch();
        JsonNode snapshot = requestFeed(WORKER, null, 2);
        assertThat(snapshot.get("unread").asInt()).isEqualTo(3);
        assertThat(snapshot.get("cursor").asText()).isEqualTo("3");
        assertThat(snapshot.get("items").get(0).get("createdSeq").asText()).isEqualTo("3");
        assertThat(snapshot.get("items").get(0).get("title").asText()).isEqualTo("维修标题");
        ready("new:4", WORKER, ASSIGNED);
        delivery.directBatch();
        JsonNode next = requestFeed(WORKER, snapshot.get("nextPageToken").asText(), 2);
        assertThat(next.get("items")).hasSize(1);
        assertThat(next.get("items").get(0).get("eventKey").asText()).isEqualTo("legacy:1");
        String token = snapshot.get("snapshotToken").asText();
        mvc.perform(put(API + "/read-all").with(as(OTHER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("snapshotToken", token))))
                .andExpect(status().isBadRequest());
        readAll(token, 3, 1);
        readAll(token, 0, 1);
        mvc.perform(get(API + "/changes?after=3").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].kind").value("CREATED"))
                .andExpect(jsonPath("$.data.items[1].readThroughSeq").value("3"))
                .andExpect(jsonPath("$.data.nextCursor").value("5"))
                .andExpect(jsonPath("$.data.unread").value(1));
        mvc.perform(get(API + "/feed").with(as(OTHER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
    }

    /** AC：旧逐条标读决不越权、重复执行不增版本，也与实时增量一致。 */
    @Test
    void legacyMarkReadChangesOnlyTheOwnerOnce() throws Exception {
        ready("assigned:1", WORKER, ASSIGNED);
        ready("assigned:2", OTHER, ASSIGNED);
        delivery.directBatch();
        String id = requestFeed(WORKER, null, 20).get("items").get(0).get("id").asText();
        mvc.perform(put(API + "/" + id + "/read").with(as(OTHER, "WORKER"))).andExpect(status().isNotFound());
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(API + "/" + id + "/read").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        }
        mvc.perform(get(API).with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].read").value(true)).andExpect(jsonPath("$.data.unread").value(0));
        mvc.perform(get(API + "/changes?after=1").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].kind").value("READ"))
                .andExpect(jsonPath("$.data.items.length()").value(1)).andExpect(jsonPath("$.data.nextCursor").value("2"));
        assertThat(requestFeed(OTHER, null, 20).get("unread").asInt()).isEqualTo(1);
    }

    /** 查看目标后只标读点击时的代际；合法补报、并发设备和旧客户端保持独立。 */
    @Test
    void generationAwareReadRejectsStaleAutomaticReadAndKeepsLegacyCompatibility() throws Exception {
        ready("case:auto-read", WORKER, "EMERGENCY_SUPPLEMENT");
        delivery.directBatch();
        JsonNode initial = requestFeed(WORKER, null, 20);
        assertThat(initial.get("readGenerationEnabled").asBoolean()).isTrue();
        JsonNode notice = initial.get("items").get(0);
        String id = notice.get("id").asText();
        String seq = notice.get("createdSeq").asText();
        String readPath = API + "/" + id + "/read";
        for (String invalid : List.of("0", "-1", "abc", "9223372036854775808", "")) {
            mvc.perform(put(readPath).with(as(WORKER, "WORKER")).param("createdSeq", invalid))
                    .andExpect(status().isBadRequest());
        }
        var denied = json.readTree(mvc.perform(put(readPath).with(as(OTHER, "WORKER")).param("createdSeq", seq))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsByteArray());
        var absent = json.readTree(mvc.perform(put(API + "/99999/read").with(as(OTHER, "WORKER")).param("createdSeq", seq))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsByteArray());
        assertThat(denied.get("code")).isEqualTo(absent.get("code"));
        assertThat(denied.get("message")).isEqualTo(absent.get("message"));
        mvc.perform(put(readPath).with(as(WORKER, "WORKER")).param("createdSeq", "99"))
                .andExpect(status().isConflict());
        assertThat(requestFeed(WORKER, null, 20).get("cursor").asText()).isEqualTo("1");
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(readPath).with(as(WORKER, "WORKER")).param("createdSeq", seq)).andExpect(status().isOk());
        }
        assertThat(requestFeed(WORKER, null, 20).get("cursor").asText()).isEqualTo("2");
        transactions.executeWithoutResult(tx -> feed.reopenSupplement(WORKER, "case:auto-read"));
        mvc.perform(put(readPath).with(as(WORKER, "WORKER")).param("createdSeq", seq))
                .andExpect(status().isConflict());
        JsonNode reopened = requestFeed(WORKER, null, 20);
        assertThat(reopened.get("cursor").asText()).isEqualTo("3");
        assertThat(reopened.get("unread").asInt()).isOne();
        assertThat(reopened.get("items").get(0).get("id").asText()).isEqualTo(id);
        assertThat(reopened.get("items").get(0).get("readAt").isNull()).isTrue();
        mvc.perform(put(readPath).with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        assertThat(requestFeed(WORKER, null, 20).get("cursor").asText()).isEqualTo("4");
        assertThat(requestFeed(WORKER, null, 20).get("unread").asInt()).isZero();
        mvc.perform(put(readPath).with(as(WORKER, "WORKER")).param("createdSeq", "3"))
                .andExpect(status().isOk());
        assertThat(requestFeed(WORKER, null, 20).get("cursor").asText()).isEqualTo("4");
        feed.dismiss(WORKER, Long.parseLong(id), "3");
        mvc.perform(put(readPath).with(as(WORKER, "WORKER")).param("createdSeq", "3"))
                .andExpect(status().isNotFound());
        assertThat(requestFeed(WORKER, null, 20).get("cursor").asText()).isEqualTo("5");
    }

    /** 保留旧补报合并业务，同一行合法重开但不会被旧快照吞掉。 */
    @Test
    void supplementalReopenPreservesIdentityAndVersion() throws Exception {
        ready("case:supplement", WORKER, "EMERGENCY_SUPPLEMENT");
        delivery.directBatch();
        JsonNode initial = requestFeed(WORKER, null, 10);
        String id = initial.get("items").get(0).get("id").asText();
        readAll(initial.get("snapshotToken").asText(), 1, 0);
        transactions.executeWithoutResult(ignored -> feed.reopenSupplement(WORKER, "case:supplement"));
        readAll(initial.get("snapshotToken").asText(), 0, 1);
        JsonNode reopened = requestFeed(WORKER, null, 10).get("items").get(0);
        assertThat(reopened.get("id").asText()).isEqualTo(id);
        assertThat(reopened.get("createdSeq").asText()).isEqualTo("3");
        assertThat(reopened.get("readAt").isNull()).isTrue();
        assertThat(delivery.consume(new Envelope(1, "case:supplement", WORKER, 1, "EMERGENCY_SUPPLEMENT", null))).isTrue();
        assertThat(requestFeed(WORKER, null, 10).get("cursor").asText()).isEqualTo("3");
    }

    /** 周期无人接管按本人及险情合并；真正新提醒复用 ID，过期快照和重放不得制造重复。 */
    @Test
    void unclaimedReminderReusesNoticeAndPreservesOtherIncidents() throws Exception {
        insertCase(WORKER, WORKER);
        ready("unclaimed:1", WORKER, "EMERGENCY_UNCLAIMED");
        db.update("UPDATE dispatch_event SET emergency_case_id=1 WHERE event_key='unclaimed:1'");
        delivery.directBatch();
        JsonNode first = requestFeed(WORKER, null, 20);
        String id = first.get("items").get(0).get("id").asText();
        time.now = START.plusSeconds(120);
        ready("unclaimed:2", WORKER, "EMERGENCY_UNCLAIMED");
        db.update("UPDATE dispatch_event SET emergency_case_id=1 WHERE event_key='unclaimed:2'");
        delivery.directBatch();
        JsonNode second = requestFeed(WORKER, null, 20);
        assertThat(second.get("items")).hasSize(1);
        assertThat(second.get("unread").asInt()).isEqualTo(1);
        assertThat(second.get("items").get(0).get("id").asText()).isEqualTo(id);
        assertThat(second.get("items").get(0).get("createdSeq").asText()).isEqualTo("2");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE state='DELIVERED'", Integer.class))
                .isEqualTo(2);

        // 原已读快照不可吞掉新的代际；真正下一次提醒只重开原消息。
        readAll(first.get("snapshotToken").asText(), 0, 1);
        readAll(second.get("snapshotToken").asText(), 1, 0);
        time.now = START.plusSeconds(240);
        ready("unclaimed:3", WORKER, "EMERGENCY_UNCLAIMED");
        db.update("UPDATE dispatch_event SET emergency_case_id=1 WHERE event_key='unclaimed:3'");
        delivery.directBatch();
        JsonNode third = requestFeed(WORKER, null, 20);
        assertThat(third.get("items")).hasSize(1);
        assertThat(third.get("unread").asInt()).isEqualTo(1);
        assertThat(third.get("items").get(0).get("id").asText()).isEqualTo(id);
        assertThat(third.get("items").get(0).get("createdSeq").asText()).isEqualTo("4");
        assertThat(delivery.consume(new Envelope(1, "unclaimed:2", WORKER, 1, "EMERGENCY_UNCLAIMED", 1L))).isTrue();
        assertThat(requestFeed(WORKER, null, 20).get("cursor").asText()).isEqualTo("4");

        db.update("""
                INSERT INTO emergency_case(id,ticket_id,reporter,phase,summary,created_at,workflow_mode,duty_state,version)
                VALUES(2,2,301,'REVIEW','另一险情',?,'PRODUCTION','UNCLAIMED',0)
                """, now());
        ready("unclaimed:other", WORKER, "EMERGENCY_UNCLAIMED");
        db.update("UPDATE dispatch_event SET emergency_case_id=2,ticket_id=2 WHERE event_key='unclaimed:other'");
        ready("unclaimed:other-person", OTHER, "EMERGENCY_UNCLAIMED");
        db.update("UPDATE dispatch_event SET emergency_case_id=1 WHERE event_key='unclaimed:other-person'");
        delivery.directBatch();
        assertThat(requestFeed(WORKER, null, 20).get("items")).hasSize(2);
        assertThat(requestFeed(WORKER, null, 20).get("unread").asInt()).isEqualTo(2);
        assertThat(requestFeed(OTHER, null, 20).get("items")).hasSize(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE state='DELIVERED'", Integer.class))
                .isEqualTo(5);
    }

    /** 租约过期可重新领，旧 ACK 不覆盖；重复消费只落一条且版本只推进一次。 */
    @Test
    void leaseRecoveryLateAcknowledgementAndDuplicateAreSafe() {
        ready("lease:1", WORKER, ASSIGNED);
        var old = delivery.claim("test-one", 10).get(0);
        assertThat(delivery.claim("test-two", 10)).isEmpty();
        time.now = START.plusSeconds(61);
        assertThat(delivery.health().expiredLeases()).isEqualTo(1);
        var fresh = delivery.claim("test-two", 10).get(0);
        assertThat(fresh.token()).isNotEqualTo(old.token());
        delivery.acknowledge(old);
        assertThat(state("lease:1")).isEqualTo("CLAIMED");
        assertThat(delivery.consume(fresh.envelope())).isTrue();
        delivery.acknowledge(fresh);
        assertThat(state("lease:1")).isEqualTo("DELIVERED");
        assertThat(delivery.consume(fresh.envelope())).isTrue();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT current_rev FROM notification_feed_state", Long.class)).isEqualTo(1);
    }

    /** 与真实落箱事实不一致、取消或未知版本的信封不产生通知。 */
    @Test
    void forgedAndCancelledSourceNeverCreateNotice() {
        ready("source:1", WORKER, ASSIGNED);
        assertThat(delivery.consume(new Envelope(2, "source:1", WORKER, 1, ASSIGNED, null))).isFalse();
        assertThat(delivery.consume(new Envelope(1, "source:1", WORKER, 2, ASSIGNED, null))).isFalse();
        assertThat(delivery.consume(new Envelope(1, "source:1", OTHER, 1, ASSIGNED, null))).isFalse();
        var claim = delivery.claim("worker", 10).get(0);
        db.update("UPDATE dispatch_event SET state='CANCELLED' WHERE event_key='source:1'");
        assertThat(delivery.consume(claim.envelope())).isTrue();
        delivery.acknowledge(claim);
        assertThat(state("source:1")).isEqualTo("CANCELLED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isZero();
    }

    /** 业务回滚不留落箱，有限发布失败有停留原因，未 ACK 不视为投递成功。 */
    @Test
    void rollbackAndBoundedRetryDoNotCreateGhosts() {
        transactions.executeWithoutResult(tx -> {
            ready("rolled-back:1", WORKER, ASSIGNED);
            tx.setRollbackOnly();
        });
        assertThat(delivery.claim("retry", 10)).isEmpty();
        ready("retry:1", WORKER, ASSIGNED);
        for (int i = 1; i <= 4; i++) {
            var item = delivery.claim("retry", 10).get(0);
            assertThat(item.attempt()).isEqualTo(i);
            delivery.fail(item, "BROKER_NACK");
            assertThat(delivery.claim("retry", 10)).isEmpty();
            time.now = time.now.plusSeconds(121);
        }
        assertThat(state("retry:1")).isEqualTo("FAILED");
        assertThat(db.queryForObject("SELECT failure_code FROM dispatch_event WHERE event_key='retry:1'",
                String.class)).isEqualTo("BROKER_NACK");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isZero();
        var original = new Envelope(1, "retry:1", WORKER, 1, ASSIGNED, null);
        assertThat(delivery.replayFailed(new Envelope(1, "retry:1", OTHER, 1, ASSIGNED, null))).isFalse();
        assertThat(delivery.replayFailed(original)).isTrue();
        assertThat(delivery.replayFailed(original)).isFalse();
        var replay = delivery.claim("retry", 10).get(0);
        assertThat(replay.attempt()).isEqualTo(1);
        assertThat(delivery.consume(replay.envelope())).isTrue();
        assertThat(delivery.consume(replay.envelope())).isTrue();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isEqualTo(1);
    }

    /** 同一账号并发落库时保持有序版本，跨设备追赶不出现版本洞。 */
    @Test
    void concurrentDeliveriesMaintainOneOrderedRevisionStream() throws Exception {
        ready("parallel:1", WORKER, ASSIGNED);
        ready("parallel:2", WORKER, ASSIGNED);
        var claims = delivery.claim("parallel", 10);
        var workers = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = workers.submit(() -> {
                start.await(3, TimeUnit.SECONDS);
                return delivery.consume(claims.get(0).envelope());
            });
            var second = workers.submit(() -> {
                start.await(3, TimeUnit.SECONDS);
                return delivery.consume(claims.get(1).envelope());
            });
            start.countDown();
            assertThat(first.get(8, TimeUnit.SECONDS) && second.get(8, TimeUnit.SECONDS)).isTrue();
        } finally {
            workers.shutdownNow();
        }
        assertThat(db.queryForList("SELECT revision FROM notification_change ORDER BY revision", Long.class))
                .containsExactly(1L, 2L);
        assertThat(db.queryForList("SELECT created_seq FROM notification ORDER BY created_seq", Long.class))
                .containsExactly(1L, 2L);
    }

    /** 过期增量返回重置，已签发但过期令牌不能用来批量标记。 */
    @Test
    void expiredCursorsForceFullSnapshot() throws Exception {
        ready("expiry:1", WORKER, ASSIGNED);
        delivery.directBatch();
        long id = requestFeed(WORKER, null, 20).get("items").get(0).get("id").asLong();
        feed.markRead(id, WORKER);
        String token = requestFeed(WORKER, null, 20).get("snapshotToken").asText();
        time.now = START.plusSeconds(8L * 86400);
        mvc.perform(get(API + "/changes?after=0").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.resetRequired").value(true));
        mvc.perform(put(API + "/read-all").with(as(WORKER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("snapshotToken", token))))
                .andExpect(status().isBadRequest());
        mvc.perform(put(API + "/clear-read").with(as(WORKER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("snapshotToken", token))))
                .andExpect(status().isBadRequest());
        assertThat(requestFeed(WORKER, null, 20).get("readCount").asInt()).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='NOTICE_HIDE'", Integer.class)).isZero();
    }

    /** 双角色不扩大维修通知跳转权限；待派深链精确匹配、不会退回任意首条。 */
    @Test
    void notificationTargetsUseTheirOwnCurrentPermissionScope() throws Exception {
        mvc.perform(get("/api/worker/tasks/1").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        var denied = json.readTree(mvc.perform(get("/api/worker/tasks/1").with(as(OTHER, "WORKER", "ADMIN")))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsByteArray());
        var absent = json.readTree(mvc.perform(get("/api/worker/tasks/99999").with(as(OTHER, "WORKER", "ADMIN")))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsByteArray());
        assertThat(denied.get("code")).isEqualTo(absent.get("code"));
        assertThat(denied.get("message")).isEqualTo(absent.get("message"));
        mvc.perform(get("/api/admin/dispatch/queue/2").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value("2"));
        mvc.perform(get("/api/admin/dispatch/queue/1").with(as(101, "ADMIN"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/dispatch/queue/2").with(as(WORKER, "WORKER"))).andExpect(status().isForbidden());
    }

    /** 失去工单归属后旧通知和增量都不得泄露原编号或可点击目标。 */
    @Test
    void transferredHistoricalNoticeRedactsTicketAndOriginalKey() throws Exception {
        ready("assigned:1:2", WORKER, ASSIGNED);
        delivery.directBatch();
        db.update("UPDATE ticket SET assignee_id=? WHERE id=1", OTHER);
        JsonNode row = requestFeed(WORKER, null, 20).get("items").get(0);
        assertThat(row.get("ticketNo").isNull() && row.get("title").isNull() && row.get("ticketId").isNull()).isTrue();
        assertThat(row.get("eventKey").asText()).startsWith("notice:");
        assertThat(row.get("targetKind").asText()).isEqualTo("NONE");
        mvc.perform(get(API).with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(row.get("id").asText()))
                .andExpect(jsonPath("$.data.items[0].ticketId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].ticketNo").doesNotExist());
        mvc.perform(put(API + "/" + row.get("id").asText() + "/read").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk());
        mvc.perform(get(API + "/changes?after=0").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].notice.ticketNo").doesNotExist());
    }

    /** 险情接管授予对当前事件的访问而非通用工单访问，换接管人立即撤销旧目标。 */
    @Test
    void emergencyHistoryUsesLiveDutyAndAdminPermission() throws Exception {
        insertCase(WORKER, WORKER);
        db.update("UPDATE ticket SET assignee_id=? WHERE id=1", OTHER);
        readyCase("emergency:1:old", WORKER);
        readyCase("emergency:1:admin", 101);
        delivery.directBatch();
        JsonNode claimed = requestFeed(WORKER, null, 20).get("items").get(0);
        assertThat(claimed.get("targetKind").asText()).isEqualTo("EMERGENCY_CASE");
        assertThat(claimed.get("caseId").asText()).isEqualTo("1");
        assertThat(claimed.get("ticketNo").isNull()).isTrue();
        db.update("UPDATE emergency_case SET owner_id=?,claimed_by=? WHERE id=1", OTHER, OTHER);
        JsonNode revoked = requestFeed(WORKER, null, 20).get("items").get(0);
        assertThat(revoked.get("caseId").isNull()).isTrue();
        assertThat(revoked.get("targetKind").asText()).isEqualTo("NONE");
        assertThat(revoked.get("eventKey").asText()).startsWith("notice:");
        mvc.perform(get(API).with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].caseId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].ticketNo").doesNotExist());
        mvc.perform(get(API + "/feed").with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].caseId").value("1"))
                .andExpect(jsonPath("$.data.items[0].ticketNo").value("NOTICE00000000001"))
                .andExpect(jsonPath("$.data.items[0].targetKind").value("EMERGENCY_CASE"));
        // 未接管的交接责任人仅在不超时且符合资格时可访问。
        db.update("UPDATE emergency_case SET owner_id=?,claimed_by=NULL,duty_state='HANDOVER',deadline=? WHERE id=1",
                WORKER, Timestamp.from(START.plusSeconds(1)));
        assertThat(requestFeed(WORKER, null, 20).get("items").get(0).get("caseId").asText()).isEqualTo("1");
        time.now = START.plusSeconds(2);
        assertThat(requestFeed(WORKER, null, 20).get("items").get(0).get("caseId").isNull()).isTrue();
    }

    /** 真实新补报即使原通知仍未读，也必须使另一设备的旧标读快照失效于该提醒。 */
    @Test
    void unreadSupplementMergeAdvancesSequenceAndPreservesNewReminder() throws Exception {
        insertCase(WORKER, WORKER);
        transactions.executeWithoutResult(tx -> emergencyNotices.supplement(1, 0, 0, WORKER));
        delivery.directBatch();
        JsonNode initial = requestFeed(WORKER, null, 20);
        transactions.executeWithoutResult(tx -> emergencyNotices.supplement(1, 0, 1, WORKER));
        readAll(initial.get("snapshotToken").asText(), 0, 1);
        JsonNode after = requestFeed(WORKER, null, 20).get("items").get(0);
        assertThat(after.get("id")).isEqualTo(initial.get("items").get(0).get("id"));
        assertThat(after.get("createdSeq").asText()).isEqualTo("2");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isEqualTo(1);
    }

    /** 补报合并必须等待消费者锁的旧落箱，不能漏掉已落库且刚标读的提醒。 */
    @Test
    void concurrentSupplementWaitsForConsumerBeforeCoalescing() throws Exception {
        insertCase(WORKER, WORKER);
        transactions.executeWithoutResult(tx -> emergencyNotices.supplement(1, 0, 0, WORKER));
        var claim = delivery.claim("supplement-race", 10).get(0);
        var committed = new CountDownLatch(1);
        var allowCommit = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        var threads = Executors.newFixedThreadPool(2);
        try {
            var consumer = threads.submit(() -> transactions.executeWithoutResult(tx -> {
                assertThat(delivery.consume(claim.envelope())).isTrue();
                long id = db.queryForObject("SELECT id FROM notification", Long.class);
                feed.markRead(id, WORKER);
                committed.countDown();
                await(allowCommit);
            }));
            assertThat(committed.await(5, TimeUnit.SECONDS)).isTrue();
            var supplement = threads.submit(() -> transactions.executeWithoutResult(tx -> {
                started.countDown();
                emergencyNotices.supplement(1, 0, 1, WORKER);
            }));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            try {
                Thread.sleep(100);
                assertThat(supplement.isDone()).isFalse();
            } finally {
                allowCommit.countDown();
            }
            consumer.get(8, TimeUnit.SECONDS);
            supplement.get(8, TimeUnit.SECONDS);
        } finally {
            allowCommit.countDown();
            threads.shutdownNow();
        }
        assertThat(requestFeed(WORKER, null, 20).get("unread").asInt()).isEqualTo(1);
        assertThat(db.queryForObject("SELECT created_seq FROM notification", Long.class)).isEqualTo(3);
    }

    /** 已结案险情的未投递失败提醒必须取消而保留失败码，重放与迟到消费者不复活。 */
    @Test
    void closedCaseCannotReplayFailedNotification() {
        insertCase(WORKER, WORKER);
        readyCase("emergency:1:failed", WORKER);
        var claim = delivery.claim("dead-intent", 10).get(0);
        assertThat(delivery.deadLetter(claim.envelope(), "CONSUME_EXHAUSTED")).isTrue();
        assertThat(delivery.terminalDeadPending(claim.envelope())).isTrue();
        transactions.executeWithoutResult(tx -> {
            db.update("UPDATE emergency_case SET phase='RESOLVED' WHERE id=1");
            emergencies.cancelPendingNotices(1);
        });
        assertThat(state("emergency:1:failed")).isEqualTo("CANCELLED");
        assertThat(db.queryForObject("SELECT failure_code FROM dispatch_event WHERE event_key=?",
                String.class, "emergency:1:failed")).isEqualTo("CONSUME_EXHAUSTED");
        assertThat(delivery.replayFailed(claim.envelope())).isFalse();
        assertThat(delivery.terminalDeadPending(claim.envelope())).isFalse();
        assertThat(delivery.consume(claim.envelope())).isTrue();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isZero();
    }

    /** 分页默认 20 与冻结 API 保持一致。 */
    @Test
    void feedDefaultsToTwenty() throws Exception {
        for (int i = 0; i < 21; i++) {
            ready("default:" + i, WORKER, ASSIGNED);
        }
        delivery.directBatch();
        mvc.perform(get(API + "/feed").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(20)).andExpect(jsonPath("$.data.unread").value(21));
    }

    /** 本人单条已读才可隐去，重复请求无副作用，兼容旧列表和签发页。 */
    @Test
    void dismissOwnedReadIsSoftAndIdempotent() throws Exception {
        ready("dismiss:one", WORKER, ASSIGNED);
        ready("dismiss:other", OTHER, ASSIGNED);
        delivery.directBatch();
        JsonNode initial = requestFeed(WORKER, null, 20);
        JsonNode notice = initial.get("items").get(0);
        String id = notice.get("id").asText();
        String seq = notice.get("createdSeq").asText();
        assertThat(initial.get("dismissalEnabled").asBoolean()).isTrue();
        assertThat(initial.get("readCount").asInt()).isZero();
        for (String invalid : List.of("0", "-1", "abc", "9223372036854775808")) {
            mvc.perform(delete(API + "/" + invalid).with(as(WORKER, "WORKER")).param("createdSeq", seq))
                    .andExpect(status().isBadRequest());
            mvc.perform(delete(API + "/" + id).with(as(WORKER, "WORKER")).param("createdSeq", invalid))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(delete(API + "/" + id).with(as(WORKER, "WORKER"))).andExpect(status().isBadRequest());
        mvc.perform(delete(API + "/" + id).with(as(WORKER, "WORKER")).param("createdSeq", seq))
                .andExpect(status().isConflict());
        var denied = json.readTree(mvc.perform(delete(API + "/" + id).with(as(OTHER, "WORKER"))
                .param("createdSeq", seq)).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsByteArray());
        var absent = json.readTree(mvc.perform(delete(API + "/99999").with(as(OTHER, "WORKER"))
                .param("createdSeq", seq)).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsByteArray());
        assertThat(denied.get("code")).isEqualTo(absent.get("code"));
        assertThat(denied.get("message")).isEqualTo(absent.get("message"));
        mvc.perform(put(API + "/" + id + "/read").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        assertThat(requestFeed(WORKER, null, 20).get("readCount").asInt()).isEqualTo(1);
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(API + "/" + id).with(as(WORKER, "WORKER")).param("createdSeq", seq))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.affected").value(i == 0 ? 1 : 0))
                    .andExpect(jsonPath("$.data.readCount").value(0)).andExpect(jsonPath("$.data.cursor").value("3"));
        }
        assertThat(requestFeed(WORKER, null, 20).get("items")).isEmpty();
        mvc.perform(get(API).with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE state='DELIVERED'", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='NOTICE_HIDE' AND actor_user_id=202",
                Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification WHERE id=? AND read_at IS NOT NULL AND deleted_at IS NOT NULL",
                Integer.class, Long.parseLong(id))).isEqualTo(1);
        assertThat(requestFeed(OTHER, null, 20).get("unread").asInt()).isEqualTo(1);
        // 老客户端识别不到墓碑，但会被要求重建；新客户端能按精确的旧代际删除。
        mvc.perform(get(API + "/changes?after=2").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resetRequired").value(true));
        mvc.perform(get(API + "/changes?after=2&supportsHidden=true").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].kind").value("HIDDEN"))
                .andExpect(jsonPath("$.data.items[0].noticeId").value(id))
                .andExpect(jsonPath("$.data.items[0].hiddenCreatedSeq").value(seq))
                .andExpect(jsonPath("$.data.items[0].notice").doesNotExist());
        // 尚未加载旧 CREATE/READ 的新客户端，不得从增量读取已经隐去的正文。
        mvc.perform(get(API + "/changes?after=0&supportsHidden=true").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.resetRequired").value(false))
                .andExpect(jsonPath("$.data.items[0].notice").doesNotExist())
                .andExpect(jsonPath("$.data.items[2].kind").value("HIDDEN"));
        mvc.perform(get(API + "/changes?after=0").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resetRequired").value(true));
    }

    /** 全部分页清除受签发快照约束；点击后新已读、新到及未读内容都保留。 */
    @Test
    void clearReadUsesReadRevisionAcrossAllPages() throws Exception {
        for (int i = 0; i < 23; i++) {
            ready("clear:" + i, WORKER, ASSIGNED);
        }
        delivery.directBatch();
        JsonNode initial = requestFeed(WORKER, null, 22);
        for (int i = 0; i < 21; i++) {
            String id = initial.get("items").get(i).get("id").asText();
            mvc.perform(put(API + "/" + id + "/read").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        }
        JsonNode snapshot = requestFeed(WORKER, null, 20);
        assertThat(snapshot.get("readCount").asInt()).isEqualTo(21);
        assertThat(snapshot.get("unread").asInt()).isEqualTo(2);
        String afterClick = initial.get("items").get(21).get("id").asText();
        mvc.perform(put(API + "/" + afterClick + "/read").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        ready("clear:new", WORKER, ASSIGNED);
        delivery.directBatch();
        String token = snapshot.get("snapshotToken").asText();
        mvc.perform(put(API + "/clear-read").with(as(OTHER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("snapshotToken", token)))).andExpect(status().isBadRequest());
        clearRead(token, 21, 2, 1);
        clearRead(token, 0, 2, 1);
        assertThat(requestFeed(WORKER, null, 20).get("items")).hasSize(3);
        JsonNode oldPage = requestFeed(WORKER, snapshot.get("nextPageToken").asText(), 20);
        assertThat(oldPage.get("items")).hasSize(2);
        assertThat(oldPage.get("readCount").asInt()).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isEqualTo(24);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='NOTICE_HIDE'", Integer.class)).isEqualTo(21);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_change WHERE kind='HIDDEN'", Integer.class)).isEqualTo(21);
    }

    /** 合法补报可以同 ID 新代际重现；重复 MQ 不得重现，旧删请求也不能删除新代际。 */
    @Test
    void hiddenSupplementOnlyReappearsOnNewBusinessEvent() throws Exception {
        insertCase(WORKER, WORKER);
        readyCase("emergency:1:hidden", WORKER);
        var envelope = new Envelope(1, "emergency:1:hidden", WORKER, 1, "EMERGENCY_SUPPLEMENT", 1L);
        assertThat(delivery.consume(envelope)).isTrue();
        JsonNode original = requestFeed(WORKER, null, 20).get("items").get(0);
        String id = original.get("id").asText();
        String oldSeq = original.get("createdSeq").asText();
        mvc.perform(put(API + "/" + id + "/read").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        JsonNode oldSnapshot = requestFeed(WORKER, null, 20);
        mvc.perform(delete(API + "/" + id).with(as(WORKER, "WORKER")).param("createdSeq", oldSeq))
                .andExpect(status().isOk());
        assertThat(delivery.consume(envelope)).isTrue();
        assertThat(requestFeed(WORKER, null, 20).get("items")).isEmpty();
        transactions.executeWithoutResult(tx -> feed.reopenSupplement(WORKER, envelope.eventKey()));
        JsonNode reopened = requestFeed(WORKER, null, 20).get("items").get(0);
        assertThat(reopened.get("id").asText()).isEqualTo(id);
        assertThat(reopened.get("createdSeq").asText()).isEqualTo("4");
        assertThat(reopened.get("readAt").isNull()).isTrue();
        assertThat(db.queryForObject("SELECT deleted_seq FROM notification", Long.class)).isEqualTo(3);
        mvc.perform(put(API + "/" + id + "/read").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        mvc.perform(delete(API + "/" + id).with(as(WORKER, "WORKER")).param("createdSeq", oldSeq))
                .andExpect(status().isConflict());
        clearRead(oldSnapshot.get("snapshotToken").asText(), 0, 0, 1);
        mvc.perform(get(API + "/changes?after=2&supportsHidden=true").with(as(WORKER, "WORKER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].hiddenCreatedSeq").value(oldSeq))
                .andExpect(jsonPath("$.data.items[1].kind").value("CREATED"))
                .andExpect(jsonPath("$.data.items[1].notice.createdSeq").value("4"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='NOTICE_HIDE'", Integer.class)).isEqualTo(1);
    }

    /** 多设备并发：清除只影响旧快照已读，另一端刚读的通知不能被吞。 */
    @Test
    void concurrentReadAndClearDoNotHideNewlyRead() throws Exception {
        ready("clear-race:1", WORKER, ASSIGNED);
        ready("clear-race:2", WORKER, ASSIGNED);
        delivery.directBatch();
        JsonNode initial = requestFeed(WORKER, null, 20);
        long oldId = initial.get("items").get(0).get("id").asLong();
        long newId = initial.get("items").get(1).get("id").asLong();
        feed.markRead(oldId, WORKER);
        String token = requestFeed(WORKER, null, 20).get("snapshotToken").asText();
        var start = new CountDownLatch(1);
        var threads = Executors.newFixedThreadPool(2);
        try {
            var clear = threads.submit(() -> {
                await(start);
                return feed.clearRead(WORKER, token);
            });
            var read = threads.submit(() -> {
                await(start);
                feed.markRead(newId, WORKER);
            });
            start.countDown();
            assertThat(clear.get(8, TimeUnit.SECONDS).affected()).isEqualTo(1);
            read.get(8, TimeUnit.SECONDS);
        } finally {
            threads.shutdownNow();
        }
        JsonNode remaining = requestFeed(WORKER, null, 20);
        assertThat(remaining.get("items")).hasSize(1);
        assertThat(remaining.get("items").get(0).get("id").asLong()).isEqualTo(newId);
        assertThat(remaining.get("readCount").asInt()).isEqualTo(1);
        assertThat(remaining.get("unread").asInt()).isEqualTo(0);
    }

    /** 清除事务回滚时，隐去标记、审计、增量以及所有版本推进必须一并撤销。 */
    @Test
    void clearReadRollbackKeepsNotificationsAndAuditUnchanged() throws Exception {
        ready("clear-rollback:1", WORKER, ASSIGNED);
        ready("clear-rollback:2", WORKER, ASSIGNED);
        delivery.directBatch();
        JsonNode initial = requestFeed(WORKER, null, 20);
        for (JsonNode notice : initial.get("items")) {
            feed.markRead(notice.get("id").asLong(), WORKER);
        }
        JsonNode snapshot = requestFeed(WORKER, null, 20);
        assertThat(snapshot.get("cursor").asText()).isEqualTo("4");
        assertThat(snapshot.get("readCount").asInt()).isEqualTo(2);
        String token = snapshot.get("snapshotToken").asText();
        transactions.executeWithoutResult(tx -> {
            assertThat(feed.clearRead(WORKER, token).affected()).isEqualTo(2);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM notification WHERE deleted_seq IS NOT NULL",
                    Integer.class)).isEqualTo(2);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='NOTICE_HIDE'",
                    Integer.class)).isEqualTo(2);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_change WHERE kind='HIDDEN'",
                    Integer.class)).isEqualTo(2);
            assertThat(db.queryForObject("SELECT current_rev FROM notification_feed_state", Long.class)).isEqualTo(6);
            tx.setRollbackOnly();
        });
        JsonNode after = requestFeed(WORKER, null, 20);
        assertThat(after.get("items")).isEqualTo(snapshot.get("items"));
        assertThat(after.get("cursor").asText()).isEqualTo("4");
        assertThat(after.get("readCount").asInt()).isEqualTo(2);
        assertThat(after.get("unread").asInt()).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification WHERE deleted_at IS NULL AND deleted_seq IS NULL",
                Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='NOTICE_HIDE'",
                Integer.class)).isZero();
        assertThat(db.queryForList("SELECT revision FROM notification_change ORDER BY revision", Long.class))
                .containsExactly(1L, 2L, 3L, 4L);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE state='DELIVERED'", Integer.class))
                .isEqualTo(2);
        clearRead(token, 2, 0, 0);
        assertThat(requestFeed(WORKER, null, 20).get("cursor").asText()).isEqualTo("6");
    }

    /** 险情旧摘要与一般通知接口均按个人可见性过滤，不删工单或原提醒。 */
    @Test
    void emergencyLegacyAndFeedExcludeHiddenButKeepAudit() throws Exception {
        insertCase(WORKER, WORKER);
        readyCase("emergency:1:clear", WORKER);
        delivery.directBatch();
        JsonNode row = requestFeed(WORKER, null, 20).get("items").get(0);
        feed.markRead(row.get("id").asLong(), WORKER);
        feed.dismiss(WORKER, row.get("id").asLong(), row.get("createdSeq").asText());
        assertThat(feed.legacy(new CurrentUser(WORKER, "worker", "worker", List.of("WORKER"), List.of(), false), true)
                .get("items")).isEqualTo(List.of());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_case", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event", Integer.class)).isEqualTo(1);
    }

    /** 仅通过真实批量清除接口操作签发的快照。 */
    private void clearRead(String token, int affected, int unread, int readCount) throws Exception {
        mvc.perform(put(API + "/clear-read").with(as(WORKER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("snapshotToken", token))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.affected").value(affected))
                .andExpect(jsonPath("$.data.unread").value(unread)).andExpect(jsonPath("$.data.readCount").value(readCount));
    }

    /** 创建一个正式事件，合成责任关系不涉及真实用户。 */
    private void insertCase(long owner, long claimant) {
        db.update("""
                INSERT INTO emergency_case(id,ticket_id,reporter,phase,summary,created_at,workflow_mode,duty_state,
                    owner_id,claimed_by,version) VALUES(1,1,301,'REVIEW','合成险情',?,'PRODUCTION','CLAIMED',?,?,0)
                """, now(), owner, claimant);
    }

    /** 为当前测试身份建立已有的正式险情通知事实。 */
    private void readyCase(String key, long receiver) {
        ready(key, receiver, "EMERGENCY_SUPPLEMENT");
        db.update("UPDATE dispatch_event SET emergency_case_id=1 WHERE event_key=?", key);
    }

    /** 测试线程均有界等待。 */
    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    /** 在本轮隔离库插入已有业务产生的最小已提交落箱事实。 */
    private void ready(String key, long receiver, String type) {
        db.update("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,available_at,created_at)
                VALUES (?,?,1,?,'READY',?,?)
                """, key, receiver, type, now(), now());
    }

    /** 统一指定与注入时钟相同的 SQL 时间。 */
    private Timestamp now() {
        return Timestamp.from(time.now);
    }

    /** 读取落箱单一状态检查晚到确认。 */
    private String state(String key) {
        return db.queryForObject("SELECT state FROM dispatch_event WHERE event_key=?", String.class, key);
    }

    /** 兼顾真实 HTTP 响应和用于后续边界断言的快照字段。 */
    private JsonNode requestFeed(long receiver, String token, int limit) throws Exception {
        var request = get(API + "/feed").with(as(receiver, "WORKER")).param("limit", Integer.toString(limit));
        if (token != null) {
            request.param("pageToken", token);
        }
        return json.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()).get("data");
    }

    /** 批量标读仅通过真实入口。 */
    private void readAll(String token, int affected, int unread) throws Exception {
        mvc.perform(put(API + "/read-all").with(as(WORKER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("snapshotToken", token))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.affected").value(affected))
                .andExpect(jsonPath("$.data.unread").value(unread));
    }

    /** 测试使用正确角色上下文；永不访问正常系统令牌或账号信息。 */
    private RequestPostProcessor as(long id, String... roles) {
        return authentication(new UsernamePasswordAuthenticationToken(
                new CurrentUser(id, "test", "test", List.of(roles), List.of(), false), "",
                java.util.Arrays.stream(roles).map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList()));
    }
}

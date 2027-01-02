package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.service.DispatchService;
import edu.campus.repair.service.NotificationFeedService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import org.springframework.mock.web.MockMultipartFile;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 工单目录、同票审批与权限撤销的隔离数据库契约。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:task_contract;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "report.storage=target/task-contract-test", "report.ai.url=", "app.dev-seed.enabled=false",
        "dispatch.scheduler.enabled=false", "emergency.production.scheduler-enabled=false",
        "ticket.acceptance.scheduler-enabled=false", "notification.delivery.mode=DIRECT"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TaskOperationsTest {
    @Autowired private JdbcTemplate db;
    @Autowired private MockMvc mvc;
    @Autowired private DispatchService dispatch;
    @Autowired private NotificationFeedService feed;
    @Autowired private ObjectMapper json;

    /** 建合成账号与隔离工单，不查询任意真实记录。 */
    @BeforeEach
    void seed() {
        account(201, "WORKER");
        account(202, "WORKER");
        account(203, "WORKER");
        account(301, "REPORTER");
        account(101, "ADMIN");
        db.update("INSERT INTO category(id,name) VALUES(10,'工单测试照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','教学楼')");
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(201,5,TRUE),(202,5,TRUE),(203,5,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(201,10),(202,10),(203,10)");
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,description,priority,
                    status,source,accepted,created_at,sla_deadline,assignee_id,version)
                VALUES (1,'WT1',301,10,'A','教学楼','301','灯闪','灯','NORMAL','ASSIGNED',
                        'NONE',false,'2026-01-01','2099-01-02',201,1),
                       (2,'WT2',301,10,'A','教学楼','104','电源故障','电源','NORMAL','COMPLETED',
                        'NONE',false,'2026-01-02','2099-02-02',203,4)
                """);
    }

    /** 管理员可读全量且在数据库分页前按负责人和历史过滤。 */
    @Test
    void managementDirectory() throws Exception {
        mvc.perform(get("/api/tickets/management").with(as(201, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/tickets/management").param("bucket", "history").param("keyword", "维修203").param("size", "1")
                .with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.total").value(1)).andExpect(jsonPath("$.data.result.items[0].id").value("2"));
        mvc.perform(get("/api/tickets/management").param("keyword", "%").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(0));
        mvc.perform(get("/api/tickets/management").param("from", "2026-01-01").param("to", "2026-01-01")
                .param("metric", "processing").param("buildingCode", "A").param("workerId", "201")
                .param("categoryName", "工单测试照明").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(1))
                .andExpect(jsonPath("$.data.result.items[0].id").value("1"));
        mvc.perform(get("/api/tickets/management").param("from", "2026-01-02").param("metric", "processing")
                .with(as(101, "ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(0));
        db.update("UPDATE ticket SET overdue=TRUE WHERE id=2");
        mvc.perform(get("/api/tickets/management").param("metric", "overdue").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(1))
                .andExpect(jsonPath("$.data.result.items[0].id").value("2"));
        mvc.perform(get("/api/tickets/management").param("bucket", "active").param("status", "PROCESSING")
                .param("categoryId", "10").param("from", "2026-01-01").param("to", "2026-01-01")
                .with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.total").value(1)).andExpect(jsonPath("$.data.result.items[0].id").value("1"));
        mvc.perform(get("/api/tickets/management").param("exception", "overdue_all").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(1))
                .andExpect(jsonPath("$.data.result.items[0].id").value("2"))
                .andExpect(jsonPath("$.data.result.items[0].overdue").value(true));
        mvc.perform(get("/api/tickets/management").param("exception", "overdue").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(0));
        mvc.perform(get("/api/tickets/management/1").with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ticket.id").value("1")).andExpect(jsonPath("$.data.ticket.chatAvailable").value(false))
                .andExpect(jsonPath("$.data.reassignable").value(true)).andExpect(jsonPath("$.data.dispatchable").value(false));
        db.update("UPDATE ticket SET status='PENDING' WHERE id=1");
        mvc.perform(get("/api/tickets/management").param("bucket", "active").param("status", "NEEDS_DISPATCH")
                .with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.total").value(1)).andExpect(jsonPath("$.data.result.items[0].id").value("1"));
        db.update("UPDATE ticket SET status='NEEDS_DISPATCH' WHERE id=1");
        mvc.perform(get("/api/tickets/management").param("bucket", "active").param("status", "NEEDS_DISPATCH")
                .with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.total").value(1)).andExpect(jsonPath("$.data.result.items[0].id").value("1"));
    }

    /** 并存的第二申请被拒，审批后旧负责人无权，写一组通知。 */
    @Test
    void transferAndRevoke() throws Exception {
        db.update("INSERT INTO ticket_collaborator VALUES(1,203)");
        submit(201, "TRANSFER", "202").andExpect(status().isOk());
        submit(201, "COLLABORATE", "203").andExpect(status().isConflict());
        long id = pendingId();
        decide(id, true).andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(2));
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=1", Long.class)).isEqualTo(202L);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_collaborator WHERE ticket_id=1", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE event_type='TASK_REQUEST_APPROVED'",
                Integer.class)).isEqualTo(2);
        mvc.perform(get("/api/worker/tasks/1").with(as(201, "WORKER"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/worker/tasks/1").with(as(203, "WORKER"))).andExpect(status().isNotFound());
        decide(id, true).andExpect(status().isConflict());
    }

    /** 协办不换负责人，不给完成或再申请权；离岗候选审批生效前重新验证。 */
    @Test
    void collaborationScopeAndRevalidation() throws Exception {
        submit(201, "COLLABORATE", "202").andExpect(status().isOk());
        long id = pendingId();
        db.update("UPDATE dispatch_worker_profile SET on_duty=FALSE WHERE worker_id=202");
        // 单独事务集成回归另验回滚；这里不在同一测试事务内继续办理失败后的申请。
        decide(id, true).andExpect(status().isBadRequest());
    }

    /** 成功协办后负责人不变，协办不能执行完工或非法接管。 */
    @Test
    void collaborationCannotCompleteOrSubmit() throws Exception {
        submit(201, "COLLABORATE", "202").andExpect(status().isOk());
        decide(pendingId(), true).andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=1", Long.class)).isEqualTo(201L);
        mvc.perform(get("/api/worker/tasks/1").with(as(202, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.collaborator").value(true));
        submit(202, "TRANSFER", "203").andExpect(status().isNotFound());
        mvc.perform(post("/api/worker/tasks/1/complete").with(as(202, "WORKER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}")).andExpect(status().isForbidden());
    }

    /** 维修完成不被待审阻塞，并废止旧申请保留明确的系统原因。 */
    @Test
    void completionExpiresPending() throws Exception {
        submit(201, "TRANSFER", "202").andExpect(status().isOk());
        long old = pendingId();
        mvc.perform(post("/api/worker/tasks/1/complete").with(as(201, "WORKER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}")).andExpect(status().isOk());
        var row = db.queryForMap("SELECT status,decided_by,decision_reason FROM task_request WHERE id=?", old);
        assertThat(row).containsEntry("status", "REJECTED").containsEntry("decided_by", null)
                .containsEntry("decision_reason", "负责人已完成维修");
        decide(old, true).andExpect(status().isConflict());
    }

    /** 同轮退回不自动回派本人，只有原工仍合格时必须留在队列；管理员可人工选择返回。 */
    @Test
    void returnedTaskWaitsAndManualCanChooseOriginal() throws Exception {
        db.update("UPDATE dispatch_worker_profile SET on_duty=FALSE WHERE worker_id IN (202,203)");
        mvc.perform(post("/api/worker/tasks/1/return").with(as(201, "WORKER"))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"version":1,"reason":"无法处理"}
                        """)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/tickets/1/dispatch-candidates").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.reason").value("NO_CANDIDATE"))
                .andExpect(jsonPath("$.data.items[0].workerId").value("201"))
                .andExpect(jsonPath("$.data.items[0].manualOnly").value(true));
        dispatch.automatic(1);
        assertThat(db.queryForObject("SELECT status FROM ticket WHERE id=1", String.class)).isEqualTo("PENDING");
        assertThat(db.queryForObject("SELECT reason FROM dispatch_job WHERE ticket_id=1", String.class)).isEqualTo("NO_CANDIDATE");
        dispatch.manual(1, 2, 201L, 101, null);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=1", Long.class)).isEqualTo(201L);
    }

    /** 有其它合格人员时保留原工单的提交时间与正常自动候选。 */
    @Test
    void returnedTaskDispatchesToAnotherWorker() throws Exception {
        var created = db.queryForObject("SELECT created_at FROM ticket WHERE id=1", Timestamp.class);
        mvc.perform(post("/api/worker/tasks/1/return").with(as(201, "WORKER"))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"version":1,"reason":"无法处理"}
                        """)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/tickets/1/dispatch-candidates").with(as(101, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.reason").value("CANDIDATES_AVAILABLE"))
                .andExpect(jsonPath("$.data.items[0].manualOnly").doesNotExist())
                .andExpect(jsonPath("$.data.items[2].workerId").value("201"))
                .andExpect(jsonPath("$.data.items[2].manualOnly").value(true));
        dispatch.automatic(1);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=1", Long.class)).isIn(202L, 203L);
        assertThat(db.queryForObject("SELECT created_at FROM ticket WHERE id=1", Timestamp.class)).isEqualTo(created);
    }

    /** 容量变化时审批重新校验目标，避免读取审批页后新派单挤占容量。 */
    @Test
    void transferRechecksCapacityAfterSubmission() throws Exception {
        db.update("UPDATE dispatch_worker_profile SET max_load=1 WHERE worker_id=202");
        submit(201, "TRANSFER", "202").andExpect(status().isOk());
        long request = pendingId();
        db.update("UPDATE ticket SET assignee_id=202,status='ASSIGNED' WHERE id=2");
        decide(request, true).andExpect(status().isConflict());
        assertThat(pendingId()).isEqualTo(request);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=1", Long.class)).isEqualTo(201L);
        mvc.perform(post("/api/admin/task-requests/" + request + "/decision").with(as(101, "ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"version":1,"approved":true,"confirmedLoad":{"load":1,"maxLoad":1}}
                        """)).andExpect(status().isOk());
        assertOverloadRecorded();
    }

    /** 满载时仍可发起转派，但管理员改派须确认准确负载，资格变化后仍禁止。 */
    @Test
    void manualReassignmentChecksLoadAndEligibility() throws Exception {
        db.update("UPDATE dispatch_worker_profile SET max_load=1 WHERE worker_id=202");
        db.update("UPDATE ticket SET assignee_id=202,status='ASSIGNED' WHERE id=2");
        submit(201, "TRANSFER", "202").andExpect(status().isOk());
        mvc.perform(get("/api/admin/task-reassignments/1").with(as(101, "ADMIN")))
                .andExpect(jsonPath("$.data.candidates[1].id").value("202"))
                .andExpect(jsonPath("$.data.candidates[1].canTransfer").value(true));
        String body = """
                {"version":1,"targetId":"202","reason":"同楼支援","confirmedLoad":{"load":1,"maxLoad":1}}
                """;
        String path = "/api/admin/task-reassignments/1";
        mvc.perform(post(path).with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("\"load\":1", "\"load\":2"))).andExpect(status().isConflict());
        db.update("UPDATE dispatch_worker_profile SET on_duty=FALSE WHERE worker_id=202");
        mvc.perform(post(path).with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest());
        db.update("UPDATE dispatch_worker_profile SET on_duty=TRUE WHERE worker_id=202");
        mvc.perform(post(path).with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk());
        assertOverloadRecorded();
    }

    /** 仅剩满载候选时，重试自动派单仍等待，管理员点名并确认才生效。 */
    @Test
    void fullWorkerRequiresExplicitManualConfirmation() throws Exception {
        db.update("UPDATE dispatch_worker_profile SET max_load=1, on_duty=(worker_id=202)");
        db.update("UPDATE ticket SET assignee_id=202,status='ASSIGNED' WHERE id=2");
        db.update("UPDATE ticket SET assignee_id=NULL,status='PENDING' WHERE id=1");
        mvc.perform(get("/api/admin/tickets/1/dispatch-candidates").with(as(101, "ADMIN")))
                .andExpect(jsonPath("$.data.reason").value("NO_CANDIDATE"))
                .andExpect(jsonPath("$.data.items[0].manualOnly").value(true));
        String path = "/api/admin/tickets/1/dispatch";
        mvc.perform(post(path).with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON).content("""
                {"version":1,"confirmedLoad":{"load":1,"maxLoad":1}}
                """)).andExpect(jsonPath("$.data.status").value("PENDING"));
        mvc.perform(post(path).with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON).content("""
                {"version":1,"workerId":"202"}
                """)).andExpect(status().isConflict());
        mvc.perform(post(path).with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON).content("""
                {"version":1,"workerId":"202","confirmedLoad":{"load":1,"maxLoad":1}}
                """)).andExpect(status().isOk());
        assertOverloadRecorded();

        // 真实自动扫描在超限及刚回到上限时都必须等待，释放最后一席后才恢复派单。
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,description,
                    priority,status,source,accepted,created_at,sla_deadline,version)
                SELECT 3,'WT3',reporter_id,category_id,building_code,building,room,title,description,
                    priority,'PENDING',source,accepted,created_at,sla_deadline,0 FROM ticket WHERE id=1
                """);
        dispatch.enqueue(3, Instant.parse("2026-01-02T00:00:00Z"));
        mvc.perform(get("/api/admin/tickets/3/dispatch-candidates").with(as(101, "ADMIN")))
                .andExpect(jsonPath("$.data.items[0].load").value(2))
                .andExpect(jsonPath("$.data.items[0].capacityPoints").value(0.0))
                .andExpect(jsonPath("$.data.items[0].manualOnly").value(true));
        dispatch.automatic(3);
        assertThat(db.queryForObject("SELECT state FROM dispatch_job WHERE ticket_id=3", String.class)).isEqualTo("WAITING");
        db.update("UPDATE ticket SET status='COMPLETED' WHERE id=1");
        dispatch.automatic(3);
        assertThat(db.queryForObject("SELECT status FROM ticket WHERE id=3", String.class)).isEqualTo("PENDING");
        db.update("UPDATE ticket SET status='COMPLETED' WHERE id=2");
        dispatch.automatic(3);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=3", Long.class)).isEqualTo(202L);
    }

    /** 核实实际归属及派单历史里的操作人和负载变化。 */
    private void assertOverloadRecorded() {
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=1", Long.class)).isEqualTo(202L);
        assertThat(db.queryForObject("SELECT reason FROM dispatch_record WHERE ticket_id=1 AND actor_id=101",
                String.class)).contains("1/1", "2/1");
    }

    /** 失去任务归属后仍有历史提醒，但不再收到原工单的私有标题或深链。 */
    @Test
    void revokedWorkerNotificationIsOpaque() throws Exception {
        submit(201, "TRANSFER", "202").andExpect(status().isOk());
        long request = pendingId();
        decide(request, true).andExpect(status().isOk());
        feed.persist(201, 1, "task-request:" + request + ":approved", "TASK_REQUEST_APPROVED",
                Timestamp.from(Instant.now()), null);
        mvc.perform(get("/api/notifications/feed").with(as(201, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].targetKind").value("NONE"))
                .andExpect(jsonPath("$.data.items[0].ticketId").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.items[0].title").value(org.hamcrest.Matchers.nullValue()));
    }

    /** 协办照片使用单独用途；换负责人后旧协办无法读取，即使仍知道文件编号。 */
    @Test
    void collaborationPhotoRevoked() throws Exception {
        submit(201, "COLLABORATE", "202").andExpect(status().isOk());
        decide(pendingId(), true).andExpect(status().isOk());
        byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+iR4QAAAAASUVORK5CYII=");
        String upload = mvc.perform(multipart("/api/worker/tasks/1/collaboration/uploads")
                .file(new MockMultipartFile("file", "现场.png", "image/png", png))
                .param("version", "1").with(as(202, "WORKER"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String photo = json.readTree(upload).path("data").path("id").asText();
        mvc.perform(post("/api/worker/tasks/1/collaboration/evidence").with(as(202, "WORKER"))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"version":1,"photoIds":["%s"]}
                        """.formatted(photo))).andExpect(status().isOk());
        mvc.perform(get("/api/files/" + photo).with(as(202, "WORKER"))).andExpect(status().isOk());
        mvc.perform(post("/api/admin/task-reassignments/1").with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"version":1,"targetId":"203","reason":"调度调整"}
                        """)).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=1", Long.class)).isEqualTo(203L);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_collaborator WHERE ticket_id=1", Integer.class)).isZero();
        mvc.perform(get("/api/files/" + photo).with(as(202, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/" + photo).with(as(203, "WORKER"))).andExpect(status().isOk());
    }

    /** 创建持久角色，避免拿仅模拟的认证角色充当数据权限。 */
    private void account(long id, String role) {
        db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(?,?,?,'ACTIVE')", id, "task-" + id, "unused");
        db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)", id, "维修" + id,
                Long.toString(20269121000000L + id));
        db.update("INSERT INTO role(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM role WHERE code=?)", role, role, role);
        db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?", id, role);
    }

    /** 配置请求的模拟 Spring 安全主体。 */
    private static RequestPostProcessor as(long user, String role) {
        return authentication(new UsernamePasswordAuthenticationToken(
                new CurrentUser(user, "test", "测试", List.of(role), List.of(), false), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /** 确保断言关心数据库实际持久化的申请 ID。 */
    private long pendingId() {
        return db.queryForObject("SELECT id FROM task_request WHERE pending_ticket_id=1", Long.class);
    }

    /** 发起一次真实 Controller 请求。 */
    private ResultActions submit(long actor, String type, String target) throws Exception {
        return mvc.perform(post("/api/worker/tasks/1/requests").with(as(actor, "WORKER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"version":1,"type":"%s","targetId":"%s","reason":"现场协助需求"}
                        """.formatted(type, target)));
    }

    /** 当前工单版本来自所选的同一审批屏。 */
    private ResultActions decide(long id, boolean approved) throws Exception {
        return mvc.perform(post("/api/admin/task-requests/" + id + "/decision").with(as(101, "ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"version":1,"approved":%s}
                        """.formatted(approved)));
    }
}

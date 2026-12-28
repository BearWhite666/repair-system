package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.ChatModels.Send;
import edu.campus.repair.service.TicketChatService;
import edu.campus.repair.service.NotificationDeliveryService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 工单通信的真实隔离HTTP事务、隐私、照片、幂等、已读和通知回归。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ticket_chat;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "report.storage=target/ticket-chat-test", "report.ai.url=", "app.dev-seed.enabled=false",
        "dispatch.scheduler.enabled=false", "emergency.production.scheduler-enabled=false",
        "ticket.acceptance.scheduler-enabled=false", "notification.delivery.mode=DIRECT"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TicketChatTest {
    private static final String CHAT = "/api/tickets/1/chat";
    private static final long REPORTER = 301;
    private static final long WORKER = 202;
    private static final long OTHER = 203;
    private static final long ADMIN = 101;
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate db;
    @Autowired private ObjectMapper json;
    @Autowired private TicketChatService chats;
    @Autowired private NotificationDeliveryService delivery;
    @Autowired private TransactionTemplate transactions;

    /** 每个测试仅操作独立合成库与隔离文件目录。 */
    @BeforeEach
    void seed() {
        for (String table : List.of("ticket_chat_read", "ticket_chat_message", "notification_change", "notification_feed_state",
                "notification", "dispatch_event", "emergency_case", "file_attachment", "ticket_log", "ticket_collaborator",
                "ticket", "category", "user_building_option", "audit_log", "user_role", "user_profile", "user_account")) {
            db.update("DELETE FROM " + table);
        }
        for (var entry : Map.of(ADMIN, "ADMIN", WORKER, "WORKER", OTHER, "WORKER", REPORTER, "REPORTER", 302L, "REPORTER").entrySet()) {
            long uid = entry.getKey();
            String role = entry.getValue();
            db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES (?,?,?,?)", uid, "chat-" + uid, "unused", "ACTIVE");
            db.update("INSERT INTO role(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM role WHERE code=?)", role, role, role);
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?", uid, role);
            db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)", uid, "成员" + uid, "staff-" + uid);
        }
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
        var now = Timestamp.from(Instant.now());
        for (long id = 1; id <= 3; id++) {
            db.update("""
                    INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,description,priority,
                      status,source,accepted,created_at,sla_deadline,assignee_id,version)
                    VALUES (?, ?, ?, 10, 'A', '图书馆', '301','真实报修标题','故障描述','NORMAL',?,'NONE',TRUE,?,?,?,1)
                    """, id, "RP20261227-" + String.format("%06d", id), id == 3 ? 302L : REPORTER,
                    id == 2 ? "PENDING" : "ASSIGNED", now, now, id == 2 ? null : WORKER);
        }
        db.update("""
                INSERT INTO ticket_log(ticket_id,actor_id,action,actor_role,to_status,created_at)
                VALUES(1,301,'CREATE','REPORTER','PENDING',?)
                """, now);
    }

    /** 仅清理由隔离库记录的本次生成文件。 */
    @AfterEach
    void removeFiles() throws Exception {
        for (String key : db.queryForList("SELECT storage_key FROM file_attachment", String.class)) {
            if (key.matches("[0-9a-f-]{36}")) {
                java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("target/ticket-chat-test").resolve(key));
            }
        }
    }

    /** 真实随机像素PNG可超过旧2MiB框架限制；业务5MiB边界不能扩大。 */
    @Test
    void acceptsValidImageAboveTwoMibButRejectsOverFiveMib() throws Exception {
        byte[] allowed = noisyPng(1200, 1000);
        assertThat(allowed.length).isBetween(2 * 1024 * 1024 + 1, 5 * 1024 * 1024);
        mvc.perform(multipart(CHAT + "/uploads").file(new MockMultipartFile("file", "large.png", "image/png", allowed))
                .with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        byte[] denied = noisyPng(1800, 1200);
        assertThat(denied.length).isGreaterThan(5 * 1024 * 1024);
        mvc.perform(multipart(CHAT + "/uploads").file(new MockMultipartFile("file", "oversize.png", "image/png", denied))
                .with(as(WORKER, "WORKER"))).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM file_attachment", Integer.class)).isOne();
    }

    /** 真正编码合成像素而不是在小图末尾拼填充字节。 */
    private byte[] noisyPng(int width, int height) throws Exception {
        var image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var random = new java.util.Random(13);
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = random.nextInt(0x1000000);
        }
        image.setRGB(0, 0, width, height, pixels, 0, width);
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    /** 详情可读取实际信息及报修照片，专用时间线不因管理员兼任扩大维修范围。 */
    @Test
    void detailAndTimelineRespectWorkerAndReporterScope() throws Exception {
        String image = ordinaryUpload();
        db.update("UPDATE file_attachment SET ticket_id=1,stage='CREATE',state='BOUND',expires_at=NULL WHERE id=?", Long.parseLong(image));
        mvc.perform(get("/api/worker/tasks/1").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reporterName").value("成员301")).andExpect(jsonPath("$.data.description").value("故障描述"))
                .andExpect(jsonPath("$.data.photographs[0].id").value(image)).andExpect(jsonPath("$.data.chatAvailable").value(true));
        mvc.perform(get("/api/tickets/1?scope=mine").with(as(REPORTER, "REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photographs[0].id").value(image));
        mvc.perform(get("/api/worker/tasks/1/timeline").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].action").value("CREATE"));
        mvc.perform(get("/api/worker/tasks/1/timeline").with(as(OTHER, "WORKER", "ADMIN"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/worker/tasks/9999/timeline").with(as(OTHER, "WORKER"))).andExpect(status().isNotFound());
        db.update("INSERT INTO ticket_collaborator(ticket_id,worker_id) VALUES(1,203)");
        mvc.perform(get("/api/worker/tasks/1").with(as(OTHER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photographs[0].id").value(image));
        mvc.perform(get("/api/files/" + image).with(as(OTHER, "WORKER"))).andExpect(status().isOk());
    }

    /** 双向真实发送、同ID重放和跨账号不能读；通知与会话游标独立。 */
    @Test
    void messagesPersistAndOwnReadIsIndependentOfBell() throws Exception {
        JsonNode first = send(REPORTER, "REPORTER", Map.of("clientMessageId", "one", "text", "故障补充"));
        JsonNode replay = send(REPORTER, "REPORTER", Map.of("clientMessageId", "one", "text", "故障补充"));
        assertThat(first.get("id")).isEqualTo(replay.get("id"));
        mvc.perform(post(CHAT + "/messages").with(as(REPORTER, "REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("clientMessageId", "one", "text", "改变内容")))).andExpect(status().isConflict());
        send(WORKER, "WORKER", Map.of("clientMessageId", "reply", "text", "我稍后到"));
        mvc.perform(get("/api/chat/unread").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].unread").value(1));
        mvc.perform(get("/api/chat/unread").with(as(ADMIN, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        delivery.directBatch();
        mvc.perform(get("/api/notifications/feed").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chatEnabled").value(true))
                .andExpect(jsonPath("$.data.items[0].targetKind").value("WORKER_CHAT"));
        long notice = db.queryForObject("SELECT id FROM notification WHERE receiver_user_id=202", Long.class);
        mvc.perform(put("/api/notifications/" + notice + "/read").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        JsonNode page = page(WORKER, "WORKER", "");
        assertThat(page.get("unread").asInt()).isEqualTo(1);
        assertThat(page.get("items")).hasSize(2);
        mvc.perform(put(CHAT + "/read").with(as(REPORTER, "REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("throughId", page.get("latestId").asText(), "readToken", page.get("readToken").asText()))))
                .andExpect(status().isBadRequest());
        mvc.perform(put(CHAT + "/read").with(as(WORKER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("throughId", page.get("latestId").asText(), "readToken", "fake"))))
                .andExpect(status().isBadRequest());
        mark(WORKER, "WORKER", page, 0);
        mark(WORKER, "WORKER", page, 0);
        assertThat(page(REPORTER, "REPORTER", "").get("unread").asInt()).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_chat_message", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE event_type='CHAT_MESSAGE'", Integer.class)).isEqualTo(2);
    }

    /** 两角色图片都是真实附件，跨工单、报修混用、管理员及失权上传者读取被拒。 */
    @Test
    void imagesBindOnceAndLoseAccessOnReassignment() throws Exception {
        String reporterImage = upload(REPORTER, "REPORTER");
        String workerImage = upload(WORKER, "WORKER");
        String ordinary = ordinaryUpload();
        send(REPORTER, "REPORTER", Map.of("clientMessageId", "img-one", "imageId", reporterImage));
        send(WORKER, "WORKER", Map.of("clientMessageId", "img-two", "imageId", workerImage));
        mvc.perform(post(CHAT + "/messages").with(as(WORKER, "WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("clientMessageId", "reuse", "imageId", workerImage)))).andExpect(status().isBadRequest());
        mvc.perform(post(CHAT + "/messages").with(as(REPORTER, "REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("clientMessageId", "ordinary", "imageId", ordinary)))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/files/" + reporterImage).with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/" + workerImage).with(as(REPORTER, "REPORTER"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/" + workerImage).with(as(ADMIN, "ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/" + workerImage).with(as(OTHER, "WORKER"))).andExpect(status().isForbidden());
        db.update("UPDATE ticket SET assignee_id=203 WHERE id=1");
        mvc.perform(get("/api/files/" + workerImage).with(as(WORKER, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(CHAT + "/messages").with(as(WORKER, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/" + workerImage).with(as(OTHER, "WORKER"))).andExpect(status().isOk());
        assertThat(page(OTHER, "WORKER", "").get("items")).hasSize(2);
    }

    /** 分页先定位第一未读，旧页水位不能吞后到内容，事务回滚没有消息或落箱。 */
    @Test
    void pagedReadPreservesNewArrivalAndRollback() throws Exception {
        send(REPORTER, "REPORTER", Map.of("clientMessageId", "before", "text", "一"));
        send(REPORTER, "REPORTER", Map.of("clientMessageId", "next", "text", "二"));
        JsonNode first = page(WORKER, "WORKER", "?limit=1");
        assertThat(first.get("hasNewer").asBoolean()).isTrue();
        assertThat(first.get("items")).hasSize(1);
        send(REPORTER, "REPORTER", Map.of("clientMessageId", "new", "text", "三"));
        mark(WORKER, "WORKER", first, 2);
        JsonNode next = page(WORKER, "WORKER", "?after=" + first.get("items").get(0).get("id").asText());
        mark(WORKER, "WORKER", next, 0);
        transactions.executeWithoutResult(tx -> {
            chats.send(new CurrentUser(REPORTER, "r", "r", List.of("REPORTER"), List.of(), false), "1",
                    new Send("rollback", "回滚", null));
            tx.setRollbackOnly();
        });
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_chat_message", Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE event_type='CHAT_MESSAGE'", Integer.class)).isEqualTo(3);
    }

    /** 未分派无法发送、完成后只读、不同报修人及管理员没有全量会话。 */
    @Test
    void currentParticipationAndTerminalStateAreEnforced() throws Exception {
        mvc.perform(get(CHAT + "/messages").with(as(OTHER, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(CHAT + "/messages").with(as(ADMIN, "ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(get(CHAT + "/messages").with(as(302, "REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/tickets/2/chat/messages").with(as(REPORTER, "REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("clientMessageId", "pending", "text", "未派")))).andExpect(status().isConflict());
        send(WORKER, "WORKER", Map.of("clientMessageId", "last", "text", "完成"));
        db.update("UPDATE ticket SET status='COMPLETED' WHERE id=1");
        assertThat(page(REPORTER, "REPORTER", "").get("canSend").asBoolean()).isFalse();
        mvc.perform(post(CHAT + "/messages").with(as(REPORTER, "REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("clientMessageId", "closed", "text", "终态")))).andExpect(status().isConflict());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_chat_message", Integer.class)).isOne();
    }

    /** 真实角色撤销后的旧主体不能再获得会话、摘要、通知目标或聊天附件。 */
    @Test
    void roleChangesAndHistoricalConversationUseTheSameParticipantDefinition() throws Exception {
        db.update("INSERT INTO user_role(user_id,role_id) SELECT 301,id FROM role WHERE code='WORKER'");
        db.update("INSERT INTO ticket_collaborator(ticket_id,worker_id) VALUES(1,301)");
        String image = upload(WORKER, "WORKER");
        send(WORKER, "WORKER", Map.of("clientMessageId", "role-image", "imageId", image));
        delivery.directBatch();
        mvc.perform(get("/api/notifications/feed").with(as(REPORTER, "REPORTER", "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].targetKind").value("USER_CHAT"));
        db.update("DELETE FROM user_role WHERE user_id=301 AND role_id=(SELECT id FROM role WHERE code='REPORTER')");
        mvc.perform(get(CHAT + "/messages").with(as(REPORTER, "REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/chat/unread").with(as(REPORTER, "REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get("/api/notifications/feed").with(as(REPORTER, "REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].targetKind").value("NONE"))
                .andExpect(jsonPath("$.data.items[0].ticketId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].title").doesNotExist());
        mvc.perform(get("/api/files/" + image).with(as(REPORTER, "REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(get(CHAT + "/messages").with(as(REPORTER, "WORKER"))).andExpect(status().isOk());
        mvc.perform(get("/api/chat/unread").with(as(REPORTER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].unread").value(1));
        mvc.perform(get("/api/notifications/feed").with(as(REPORTER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].targetKind").value("WORKER_CHAT"));
        db.update("INSERT INTO user_role(user_id,role_id) SELECT 301,id FROM role WHERE code='ADMIN'");
        mvc.perform(get(CHAT + "/messages").with(as(REPORTER, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/chat/unread").with(as(REPORTER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get("/api/notifications/feed").with(as(REPORTER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].targetKind").value("NONE"));
        mvc.perform(get("/api/files/" + image).with(as(REPORTER, "WORKER"))).andExpect(status().isForbidden());
        db.update("DELETE FROM user_role WHERE user_id=301 AND role_id=(SELECT id FROM role WHERE code IN ('ADMIN'))");
        db.update("INSERT INTO user_role(user_id,role_id) SELECT 301,id FROM role WHERE code='REPORTER'");
        db.update("DELETE FROM ticket_collaborator WHERE ticket_id=1");
        db.update("UPDATE ticket SET assignee_id=NULL WHERE id=1");
        mvc.perform(get("/api/tickets/1?scope=mine").with(as(REPORTER, "REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chatAvailable").value(true));
        assertThat(page(REPORTER, "REPORTER", "").get("canSend").asBoolean()).isFalse();
        db.update("UPDATE user_account SET status='DISABLED' WHERE id=301");
        mvc.perform(get(CHAT + "/messages").with(as(REPORTER, "REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/chat/unread").with(as(REPORTER, "REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
    }

    /** 提交真实HTTP消息并获取已提交记录。 */
    private JsonNode send(long uid, String role, Map<String, String> data) throws Exception {
        return readData(mvc.perform(post(CHAT + "/messages").with(as(uid, role)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(data))).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
    }

    /** 以本人真实权限读取页面。 */
    private JsonNode page(long uid, String role, String query) throws Exception {
        return readData(mvc.perform(get(CHAT + "/messages" + query).with(as(uid, role))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
    }

    /** 只使用本页最高真实编号和票据标读。 */
    private void mark(long uid, String role, JsonNode page, int unread) throws Exception {
        String through = page.get("items").get(page.get("items").size() - 1).get("id").asText();
        mvc.perform(put(CHAT + "/read").with(as(uid, role)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("throughId", through, "readToken", page.get("readToken").asText()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unread").value(unread));
    }

    /** 真实1像素PNG用于受控图片上传。 */
    private MockMultipartFile png() {
        byte[] data = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j0xkAAAAASUVORK5CYII=");
        return new MockMultipartFile("file", "sample.png", "image/png", data);
    }

    /** 聊天用途文件。 */
    private String upload(long uid, String role) throws Exception {
        return readData(mvc.perform(multipart(CHAT + "/uploads").file(png()).with(as(uid, role))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()).get("id").asText();
    }

    /** 旧报修用途文件。 */
    private String ordinaryUpload() throws Exception {
        return readData(mvc.perform(multipart("/api/files").file(png()).with(as(REPORTER, "REPORTER")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray()).get("id").asText();
    }

    /** 统一响应体数据。 */
    private JsonNode readData(byte[] bytes) throws Exception {
        return json.readTree(bytes).get("data");
    }

    /** 测试主体与真实数据库角色一致。 */
    private RequestPostProcessor as(long id, String... roles) {
        return authentication(new UsernamePasswordAuthenticationToken(
                new CurrentUser(id, "test", "test", List.of(roles), List.of(), false), "",
                java.util.Arrays.stream(roles).map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList()));
    }
}

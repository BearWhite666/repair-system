package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyDutyModels.Command;
import edu.campus.repair.common.dto.EmergencyModels.Result;
import edu.campus.repair.common.dto.ProductionEmergencyModels.Decision;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.service.DispatchDelivery;
import edu.campus.repair.service.EmergencyDutyService;
import edu.campus.repair.service.ProductionEmergencyClassifier;
import edu.campus.repair.service.ProductionEmergencyPoller;
import edu.campus.repair.service.ProductionEmergencyService;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 真实正式 MVC、H2 状态机与可控时钟测试；模型默认人工或注入合成结果。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:production_emergency;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "dispatch.scheduler.enabled=false","app.dev-seed.enabled=false","report.ai.url=",
        "emergency.production.scheduler-enabled=false","emergency.production.model-enabled=false",
        "emergency.production.external-data-authorized=false","emergency.production.lease-seconds=2"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(ProductionEmergencyControllerTest.TimeConfiguration.class)
class ProductionEmergencyControllerTest {
    private static final String API = "/api/emergencies";
    private static final String ADMIN = "/api/admin/emergencies";
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGMol1T/DwADeQG3Rxpc4gAAAABJRU5ErkJggg==");
    @TempDir private static Path attachments;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate db;
    @Autowired private EmergencyDutyService duty;
    @Autowired private DispatchDelivery delivery;
    @Autowired private ProductionEmergencyService service;
    @Autowired private edu.campus.repair.service.TicketAcceptanceService acceptance;
    @Autowired private ProductionEmergencyPoller poller;
    @Autowired private MutableClock time;
    @SpyBean private ProductionEmergencyClassifier classifier;

    /** 实际照片读写仅使用本测试的临时目录。 */
    @DynamicPropertySource
    static void attachmentStorage(DynamicPropertyRegistry registry) {
        registry.add("report.storage",() -> attachments.toString());
    }

    /** 独立测试通过实际时钟注入推进秒级边界，不等待实际时限。 */
    @TestConfiguration
    static class TimeConfiguration {
        @Bean @Primary MutableClock testClock() { return new MutableClock(); }
    }

    static class MutableClock extends Clock {
        private volatile Instant now = Instant.parse("2026-12-21T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now,zone); }
        @Override public Instant instant() { return now; }
        void reset() { now = Instant.parse("2026-12-21T00:00:00Z"); }
        void advance(long seconds) { now = now.plusSeconds(seconds); }
    }

    /** 每次只重建独立 H2 的合成账号和目录。 */
    @BeforeEach
    void seed() {
        time.reset();
        for (String table : List.of("emergency_sim_inbox","emergency_log","emergency_report_attachment","emergency_report",
                "notification","dispatch_event","emergency_case","dispatch_record","dispatch_job",
                "review_followup","ticket_review","ticket_log",
                "file_attachment","ticket_collaborator","ticket","emergency_duty_shift","dispatch_worker_building","dispatch_worker_skill",
                "dispatch_worker_profile","audit_log","user_role","user_profile","category","user_account","user_building_option")) {
            db.update("DELETE FROM " + table);
        }
        account(101,"ADMIN");
        account(201,"WORKER");
        account(202,"WORKER");
        account(203,"WORKER");
        account(301,"REPORTER");
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
    }

    private void account(long id,String role) {
        db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(?,?,?,'ACTIVE')",
                id,"formal-" + id,"unused");
        db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)",
                id,"测试" + id,Long.toString(20269121000000L + id));
        if (db.queryForObject("SELECT COUNT(*) FROM `role` WHERE code=?",Integer.class,role) == 0) {
            db.update("INSERT INTO `role`(code,name) VALUES(?,?)",role,role);
        }
        db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM `role` WHERE code=?",id,role);
    }

    private static CurrentUser user(long id,String role) {
        return new CurrentUser(id,"test","测试",List.of(role),List.of(),false);
    }

    private static RequestPostProcessor as(long id,String role) {
        return authentication(new UsernamePasswordAuthenticationToken(user(id,role),null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private Map<String,Object> form(String description,String priority) {
        return Map.of("description",description,"categoryId",10,"buildingCode","A","building","图书馆",
                "room","201","priority",priority,"fileIds",List.of());
    }

    private Map<String,Object> body(String event,String description) {
        return Map.of("eventKey",event,"urgentConfirmed",true,"form",form(description,"HIGH"));
    }

    private long submit(String key,String event,String text) throws Exception {
        var response = mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key",key)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body(event,text))))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).at("/data/id").asLong();
    }

    private long ordinary(String description) throws Exception {
        var response = mvc.perform(post("/api/reports").with(as(301,"REPORTER")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(form(description,"NORMAL")))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).at("/data/id").asLong();
    }

    private Map<String,Object> existing(long ticket, String description, List<?> ids) {
        return Map.of("eventKey", "ticket-" + ticket, "ticketId", Long.toString(ticket),
                "description", description, "urgentConfirmed", true, "attachmentIds", ids);
    }

    private org.springframework.test.web.servlet.ResultActions send(String key, Map<String,Object> data) throws Exception {
        return mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key",key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(data)));
    }

    private MockMultipartFile png(String name) {
        return new MockMultipartFile("file", name, "image/png", PNG);
    }

    private String uploadPhoto(long ticket,String name) throws Exception {
        var result = mvc.perform(multipart(API + "/tickets/" + ticket + "/photos").file(png(name))
                        .with(as(301,"REPORTER"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(result).at("/data/id").asText();
    }

    /** 首报和补充各自挂图，同键重复不会再次绑定，读取须具备当前险情权限。 */
    @Test
    void emergencyPhotosBindPerReportAndUseLiveScope() throws Exception {
        long order = ordinary("已有工单");
        db.update("UPDATE ticket SET assignee_id=203,status='ASSIGNED' WHERE id=?", order);
        account(302,"REPORTER");
        mvc.perform(get(API + "/capability").with(as(301,"REPORTER")))
                .andExpect(jsonPath("$.data.canAttachPhotos").value(true));
        mvc.perform(get(API + "/capability").with(as(201,"WORKER")))
                .andExpect(jsonPath("$.data.canAttachPhotos").value(false));
        String first = uploadPhoto(order, "first.png");
        String second = uploadPhoto(order, "second.png");
        mvc.perform(get("/api/files/" + first).with(as(101,"ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/" + first).with(as(301,"REPORTER")))
                .andExpect(status().isOk()).andExpect(content().bytes(PNG));
        var initial = existing(order, "首次登记", List.of(second, first));
        var created = send("report-1", initial).andExpect(status().isAccepted()).andReturn().getResponse();
        long incident = json.readTree(created.getContentAsString()).at("/data/id").asLong();
        send("report-1", initial).andExpect(status().isAccepted()).andExpect(jsonPath("$.data.id").value("" + incident));
        send("report-1", existing(order, "首次登记", List.of(first, second))).andExpect(status().isConflict());
        roster("07:00","09:00",201,202);
        poller.runRoutes();
        int beforeSupplement = version(incident);
        mvc.perform(get(ADMIN + "/" + incident).with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reports[0].photos[1].id").value(first));
        mvc.perform(get("/api/files/" + first).with(as(201,"WORKER")))
                .andExpect(status().isOk()).andExpect(content().bytes(PNG));
        time.advance(2);
        String third = uploadPhoto(order, "supplement.png");
        var supplemental = existing(order, "首次登记", List.of(third));
        send("report-2", supplemental).andExpect(status().isAccepted());
        assertThat(version(incident)).isEqualTo(beforeSupplement + 1);
        send("report-2", supplemental).andExpect(status().isAccepted());
        assertThat(version(incident)).isEqualTo(beforeSupplement + 1);
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND event_type='EMERGENCY_SUPPLEMENT'
                """, Integer.class, incident)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report WHERE case_id=?",Integer.class,incident))
                .isEqualTo(2);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?",Long.class,order)).isEqualTo(203L);
        mvc.perform(get(ADMIN + "/" + incident).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.descriptions.length()").value(2))
                .andExpect(jsonPath("$.data.reports[0].photos[0].id").value(second))
                .andExpect(jsonPath("$.data.reports[0].photos[1].id").value(first))
                .andExpect(jsonPath("$.data.reports[0].requestKey").doesNotExist())
                .andExpect(jsonPath("$.data.reports[1].photos[0].id").value(third))
                .andExpect(jsonPath("$.data.photos.length()").value(0));
        mvc.perform(get("/api/files/" + first).with(as(101,"ADMIN")))
                .andExpect(status().isOk()).andExpect(content().bytes(PNG));
        mvc.perform(get("/api/files/" + first).with(as(302,"REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/" + first).with(as(203,"WORKER"))).andExpect(status().isForbidden());
        time.advance(121);
        poller.runDuty();
        mvc.perform(get(ADMIN + "/" + incident).with(as(201,"WORKER"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/" + first).with(as(201,"WORKER"))).andExpect(status().isOk());
        mvc.perform(get(ADMIN + "/" + incident).with(as(202,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reports[1].photos[0].id").value(third));
        mvc.perform(get("/api/files/" + first).with(as(202,"WORKER")))
                .andExpect(status().isOk()).andExpect(content().bytes(PNG));
        service.decide(user(202,"WORKER"),incident,"claim",new Decision(version(incident),null,null,null));
        mvc.perform(get(ADMIN + "/" + incident).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/" + first).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        db.update("UPDATE user_account SET status='DISABLED' WHERE id=101");
        mvc.perform(get("/api/files/" + first).with(as(101,"ADMIN"))).andExpect(status().isForbidden());
    }

    /** 超量、重复、文件伪装、他人及其他工单图片均不能污染登记；失败保留可重试临时图。 */
    @Test
    void rejectsInvalidEmergencyPhotosWithoutPartialBinding() throws Exception {
        long order = ordinary("待登记原工单");
        long other = ordinary("另一工单");
        account(302,"REPORTER");
        String route = API + "/tickets/" + order + "/photos";
        mvc.perform(multipart(route).file(png("other.png")).with(as(302,"REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(multipart(route).file(png("worker.png")).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(multipart(route).file(new MockMultipartFile("file","wrong.png","image/png",new byte[] {1, 2}))
                .with(as(301,"REPORTER"))).andExpect(status().isBadRequest());
        mvc.perform(multipart(route).file(new MockMultipartFile("file","large.png","image/png",new byte[5 * 1024 * 1024 + 1]))
                .with(as(301,"REPORTER"))).andExpect(status().isBadRequest());
        String valid = uploadPhoto(order, "valid.png");
        String wrong = uploadPhoto(other, "wrong-ticket.png");
        String expired = uploadPhoto(order, "expired.png");
        db.update("UPDATE file_attachment SET expires_at=? WHERE id=?", Timestamp.from(time.instant()), Long.parseLong(expired));
        for (List<?> invalid : List.of(List.of(valid, wrong), List.of(valid, expired), List.of(valid, valid),
                List.of(valid, "3", "4", "5"), List.of(Long.parseLong(valid)))) {
            send("failed", existing(order, "测试回滚", invalid)).andExpect(status().isBadRequest());
            assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report_attachment",Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_case",Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT stage FROM file_attachment WHERE id=?",String.class,Long.parseLong(valid)))
                    .isEqualTo("EMERGENCY_TEMP");
        }
        send("failed", existing(order, "测试重试", List.of(valid))).andExpect(status().isAccepted());
        send("reused-photo", existing(order, "不重复消费", List.of(valid))).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report_attachment",Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report",Integer.class)).isEqualTo(1);
    }

    /** 真实 V15 六字段序列化摘要与 V16 缺省/空图片请求兼容。 */
    @Test
    void noEmergencyPhotosReplayLegacyFingerprint() throws Exception {
        long order = ordinary("历史工单");
        var oldRequest = new LinkedHashMap<String,Object>();
        oldRequest.put("eventKey", "ticket-" + order);
        oldRequest.put("ticketId", Long.toString(order));
        oldRequest.put("form", null);
        oldRequest.put("description", "兼容旧记录");
        oldRequest.put("urgentConfirmed", true);
        oldRequest.put("newDanger", null);
        var oldFingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(json.writeValueAsBytes(oldRequest)));
        send("old", oldRequest).andExpect(status().isAccepted());
        assertThat(db.queryForObject("SELECT fingerprint FROM emergency_report WHERE request_key='old'",String.class))
                .isEqualTo(oldFingerprint);
        db.update("UPDATE emergency_report SET fingerprint=? WHERE request_key='old'", oldFingerprint);
        send("old", existing(order, "兼容旧记录", List.of())).andExpect(status().isAccepted());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report",Integer.class)).isEqualTo(1);
    }

    private void roster(String start,String end,long primary,long backup) {
        duty.save(user(101,"ADMIN"),null,new Command(List.of(1),start,end,Long.toString(primary),
                Long.toString(backup),true,null));
    }

    private int version(long id) {
        return db.queryForObject("SELECT version FROM emergency_case WHERE id=?",Integer.class,id);
    }

    private String state(long id) {
        return db.queryForObject("SELECT duty_state FROM emergency_case WHERE id=?",String.class,id);
    }

    private String phase(long id) {
        return db.queryForObject("SELECT phase FROM emergency_case WHERE id=?",String.class,id);
    }

    private long ticket(long id) {
        return db.queryForObject("SELECT ticket_id FROM emergency_case WHERE id=?",Long.class,id);
    }

    private String job(long ticket) {
        return db.queryForObject("SELECT state FROM dispatch_job WHERE ticket_id=?",String.class,ticket);
    }

    private int priority(long ticket) {
        return db.queryForObject("SELECT hazard_priority FROM dispatch_job WHERE ticket_id=?",Integer.class,ticket);
    }

    private void mockHazard() {
        doReturn(new Result("HAZARD","疑似现场险情")).when(classifier).classify(anyString(),anyString());
    }

    /** 明确确认、防绕过、默认人工、空班、账号限流及请求幂等均走正式入口。 */
    @Test
    void confirmationManualFallbackAndQuota() throws Exception {
        mvc.perform(post("/api/reports").with(as(301,"REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(form("伪造紧急","HIGH")))).andExpect(status().isBadRequest());
        var missing = new LinkedHashMap<>(body("M","缺确认")); missing.remove("urgentConfirmed");
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","M").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(missing))).andExpect(status().isBadRequest());
        long ordinary = ordinary("普通故障");
        poller.runRoutes();
        verify(classifier,never()).classify(anyString(),anyString());
        long id = submit("A","E1","线路故障");
        assertThat(submit("A","E1","线路故障")).isEqualTo(id);
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","A").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body("E1","不同内容")))).andExpect(status().isConflict());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report WHERE case_id=?",Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket",Integer.class)).isEqualTo(2);
        assertThat(job(ticket(id))).isEqualTo("HOLD");
        poller.runRoutes();
        assertThat(phase(id)).isEqualTo("REVIEW");
        assertThat(state(id)).isEqualTo("UNCLAIMED");
        mvc.perform(get(ADMIN + "/{id}",id).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.claimableCount").value(0));
        mvc.perform(get(ADMIN + "/{id}",id).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        assertThat(db.queryForObject("SELECT summary FROM emergency_case WHERE id=?",String.class,id))
                .isEqualTo("无法判断，待核查");
        assertThat(db.queryForObject("SELECT supervisor FROM emergency_case WHERE id=?",Long.class,id)).isNull();
        assertThat(job(ticket(id))).isEqualTo("HOLD");
        assertThat(job(ordinary)).isEqualTo("READY");
        int v = version(id);
        int noticesBefore = db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=?",Integer.class,id);
        assertThat(submit("A2","E1","线路故障")).isEqualTo(id);
        assertThat(version(id)).isEqualTo(v);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=?",Integer.class,id))
                .isEqualTo(noticesBefore);
        var unchanged = new LinkedHashMap<>(body("E1","线路故障")); unchanged.put("newDanger",true);
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","A3").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(unchanged))).andExpect(status().isBadRequest());
        assertThat(submit("B","E1","线路故障出现新危险")).isEqualTo(id);
        assertThat(version(id)).isGreaterThan(v);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report WHERE case_id=?",Integer.class,id)).isEqualTo(3);
        submit("C","E2","另一个故障");
        submit("D","E3","第三个故障");
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","E").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body("E4","第四个事件")))).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.data.submitted").value(false));
        ordinary("另一普通故障");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_case WHERE workflow_mode='PRODUCTION'",Integer.class))
                .isEqualTo(3);
    }

    /** 同一事件补充新描述及租约回收后，迟到旧结果不能覆盖新代际。 */
    @Test
    void generationAndLeaseRejectStaleResults() throws Exception {
        long id = submit("A","E1","灯不亮");
        var old = service.claimRoute(id);
        assertThat(service.claimRoute(id)).isNull();
        assertThat(submit("B","E1","发现电线冒烟")).isEqualTo(id);
        var fresh = service.claimRoute(id);
        assertThat(fresh.generation()).isGreaterThan(old.generation());
        service.consume(old,new Result("HAZARD","旧结果"));
        assertThat(phase(id)).isEqualTo("ROUTING");
        time.advance(3);
        var recovered = service.claimRoute(id);
        assertThat(recovered.token()).isNotEqualTo(fresh.token());
        service.consume(fresh,new Result("HAZARD","过期租约"));
        assertThat(phase(id)).isEqualTo("ROUTING");
        service.consume(recovered,new Result("REVIEW","人工继续核查"));
        assertThat(phase(id)).isEqualTo("REVIEW");
        assertThat(job(ticket(id))).isEqualTo("HOLD");
        assertThat(priority(ticket(id))).isZero();
        long expired = submit("C","E2","另一异常");
        time.advance(9);
        assertThat(service.claimRoute(expired)).isNull();
        assertThat(phase(expired)).isEqualTo("REVIEW");
    }

    /** 两岗超时、旧通知不能授权、换班、接管资格失效及并发提醒只有一轮。 */
    @Test
    void dutyEscalationHandoverAndUnclaimed() throws Exception {
        roster("07:00","09:00",201,202);
        roster("09:00","10:00",203,201);
        mockHazard();
        long id = submit("A","E1","模拟险情"); poller.runRoutes();
        assertThat(state(id)).isEqualTo("PRIMARY");
        assertThat(priority(ticket(id))).isEqualTo(1);
        mvc.perform(get(ADMIN + "/{id}",id).with(as(203,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN + "/{id}",999999).with(as(203,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN + "/{id}",id).with(as(301,"REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN + "/{id}",999999).with(as(301,"REPORTER"))).andExpect(status().isForbidden());
        var mixed = new CurrentUser(101,"test","测试",List.of("ADMIN","WORKER"),List.of(),false);
        mvc.perform(get("/api/worker/me/emergencies").with(authentication(new UsernamePasswordAuthenticationToken(
                mixed,null,List.of(new SimpleGrantedAuthority("ROLE_ADMIN"),new SimpleGrantedAuthority("ROLE_WORKER"))))))
                .andExpect(status().isForbidden());
        delivery.runBatch();
        time.advance(121); poller.runDuty();
        assertThat(state(id)).isEqualTo("BACKUP");
        mvc.perform(get(ADMIN + "/{id}",id).with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.actions[0]").value("claim"));
        mvc.perform(post(ADMIN + "/{id}/claim",id).with(as(202,"WORKER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new Decision(version(id),null,null,null)))).andExpect(status().isOk());
        assertThat(state(id)).isEqualTo("CLAIMED");
        time.advance(3600); poller.runDuty();
        assertThat(db.queryForObject("SELECT claimed_by FROM emergency_case WHERE id=?",Long.class,id)).isEqualTo(202L);
        mvc.perform(post(ADMIN + "/{id}/handover",id).with(as(101,"ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new Decision(version(id),null,"交接现场","203")))).andExpect(status().isOk());
        assertThat(state(id)).isEqualTo("HANDOVER");
        service.decide(user(203,"WORKER"),id,"claim",new Decision(version(id),null,null,null));
        db.update("UPDATE user_account SET status='DISABLED' WHERE id=203");
        poller.runDuty();
        assertThat(state(id)).isEqualTo("UNCLAIMED");
        assertThat(db.queryForObject("SELECT owner_id FROM emergency_case WHERE id=?",Long.class,id)).isNull();
        int before = db.queryForObject("SELECT reminder_number FROM emergency_case WHERE id=?",Integer.class,id);
        db.update("UPDATE dispatch_event SET state='FAILED' WHERE emergency_case_id=? AND event_type='EMERGENCY_UNCLAIMED'",id);
        mvc.perform(get(ADMIN).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].notificationFailed").value(true));
        time.advance(121);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(() -> service.advanceDuty(id));
            var b=pool.submit(() -> service.advanceDuty(id));
            a.get();b.get();
        } finally {pool.shutdownNow();}
        assertThat(db.queryForObject("SELECT reminder_number FROM emergency_case WHERE id=?",Integer.class,id))
                .isEqualTo(before+1);
        service.decide(user(101,"ADMIN"),id,"review",new Decision(version(id),"RESOLVED","已核实处理",null));
        assertThat(state(id)).isEqualTo("CLOSED");
        time.advance(300);poller.runDuty();
        assertThat(db.queryForObject("SELECT reminder_number FROM emergency_case WHERE id=?",Integer.class,id))
                .isEqualTo(before+1);
    }

    /** 历史失败不被删除；只有同一接收人和通知类型的后续真实落箱才解除异常。 */
    @Test
    void notificationFailureClearsOnlyAfterMatchingLaterDelivery() throws Exception {
        roster("07:00","09:00",201,202);
        long id = submit("A","E1","待核查");
        poller.runRoutes();
        time.advance(121); poller.runDuty();
        time.advance(181); poller.runDuty();
        assertThat(state(id)).isEqualTo("UNCLAIMED");
        delivery.runBatch();
        assertNotificationFailure(id,false);
        // 保留一个管理员真实历史失败；其他接收人已投递并不能替它解除。
        db.update("""
                UPDATE dispatch_event SET state='FAILED',attempts=4,failure_code='UNAVAILABLE'
                WHERE emergency_case_id=? AND receiver_user_id=101 AND event_type='EMERGENCY_UNCLAIMED'
                """,id);
        assertNotificationFailure(id,true);
        Timestamp later = Timestamp.from(time.instant().plusSeconds(1));
        // 另一种通知已成功也不能覆盖无人接管提醒失败。
        db.update("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,
                  available_at,created_at,emergency_case_id)
                VALUES ('test-unrelated-success',101,?,'EMERGENCY_SUPPLEMENT','DELIVERED',?,?,?)
                """,ticket(id),later,later,id);
        assertNotificationFailure(id,true);
        time.advance(121); poller.runDuty();
        // 新提醒已创建，但尚未真正送达：旧异常仍有效。
        assertNotificationFailure(id,true);
        delivery.runBatch();
        assertNotificationFailure(id,false);
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND receiver_user_id=101
                    AND state='FAILED' AND failure_code='UNAVAILABLE'
                """,Integer.class,id)).isEqualTo(1);
        time.advance(121); poller.runDuty();
        db.update("""
                UPDATE dispatch_event SET state='FAILED',attempts=4,failure_code='UNAVAILABLE'
                WHERE emergency_case_id=? AND receiver_user_id=101 AND event_type='EMERGENCY_UNCLAIMED'
                    AND state='READY'
                """,id);
        assertNotificationFailure(id,true);
    }

    /** 同时核对管理员列表与详情的当前投递异常投影。 */
    private void assertNotificationFailure(long id, boolean expected) throws Exception {
        mvc.perform(get(ADMIN).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].notificationFailed").value(expected));
        mvc.perform(get(ADMIN + "/{id}",id).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.notificationFailed").value(expected));
    }

    /** 无人接管分支：主岗失效直转备岗，备岗超时后才到管理员提醒。 */
    @Test
    void unavailablePrimaryAndBackupTimeout() throws Exception {
        roster("07:00","09:00",201,202);
        db.update("UPDATE user_account SET status='DISABLED' WHERE id=201");
        long id = submit("A","E1","需核查");poller.runRoutes();
        assertThat(state(id)).isEqualTo("BACKUP");
        time.advance(181);poller.runDuty();
        assertThat(state(id)).isEqualTo("UNCLAIMED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND event_type='EMERGENCY_UNCLAIMED'",
                Integer.class,id)).isEqualTo(2);
        mvc.perform(get(ADMIN + "/{id}",id).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN + "/{id}",id).with(as(202,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.claimableCount").value(1));
    }

    /** 主备超时后仍共同可接；首次无人接管提示双岗，周期提醒只发管理员，同时抢占仅一人成功。 */
    @Test
    void bothDutyWorkersCanClaimAfterBothTimeouts() throws Exception {
        roster("07:00","09:00",201,202);
        long id = submit("A","E1","待核查");
        poller.runRoutes();
        String list = "/api/worker/me/emergencies";
        mvc.perform(get(list).with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(Long.toString(id)))
                .andExpect(jsonPath("$.data[0].claimableCount").value(1));
        mvc.perform(get(list).with(as(202,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        time.advance(120);
        // 尚未轮询时过期资格也对称开放；轮询后从 PRIMARY 升 BACKUP 不撤主岗。
        mvc.perform(get(list).with(as(202,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].actions[0]").value("claim"));
        poller.runDuty();
        assertThat(state(id)).isEqualTo("BACKUP");
        time.advance(180);
        poller.runDuty();
        assertThat(state(id)).isEqualTo("UNCLAIMED");
        for (long worker : List.of(201L,202L)) {
            mvc.perform(get(list).with(as(worker,"WORKER"))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].id").value(Long.toString(id)))
                    .andExpect(jsonPath("$.data[0].actions[0]").value("claim"))
                    .andExpect(jsonPath("$.data[0].claimableCount").value(2));
            mvc.perform(get(ADMIN + "/{id}",id).with(as(worker,"WORKER"))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.incident.claimableCount").value(2));
        }
        mvc.perform(get(list).with(as(203,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        assertThat(db.queryForList("SELECT receiver_user_id FROM dispatch_event WHERE emergency_case_id=? "
                + "AND event_type='EMERGENCY_UNCLAIMED'",Long.class,id)).containsExactlyInAnyOrder(101L,201L,202L);
        delivery.runBatch();
        // 非维修负责人的值班工只能得到真实事件深链，不因此获得普通工单范围。
        for (long worker : List.of(201L,202L)) {
            mvc.perform(get("/api/notifications/feed").with(as(worker,"WORKER"))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items[0].caseId").value(Long.toString(id)))
                    .andExpect(jsonPath("$.data.items[0].targetKind").value("EMERGENCY_CASE"))
                    .andExpect(jsonPath("$.data.items[0].ticketNo").doesNotExist());
        }
        time.advance(301);
        poller.runDuty();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? "
                + "AND event_type='EMERGENCY_UNCLAIMED' AND receiver_user_id IN (201,202)",Integer.class,id)).isEqualTo(2);
        int expected = version(id);
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> raceClaim(start,201,id,expected));
            var second = pool.submit(() -> raceClaim(start,202,id,expected));
            start.countDown();
            assertThat(List.of(first.get(),second.get())).containsExactlyInAnyOrder(true,false);
        } finally {
            pool.shutdownNow();
        }
        long winner = db.queryForObject("SELECT claimed_by FROM emergency_case WHERE id=?",Long.class,id);
        long loser = winner == 201 ? 202 : 201;
        assertThat(db.queryForObject("SELECT owner_id FROM emergency_case WHERE id=?",Long.class,id)).isEqualTo(winner);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_log WHERE case_id=? AND action='CLAIM'",Integer.class,id))
                .isEqualTo(1);
        mvc.perform(get(list).with(as(loser,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get(ADMIN + "/{id}",id).with(as(loser,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN + "/{id}",id).with(as(winner,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.claimableCount").value(0));
        mvc.perform(get("/api/notifications/feed").with(as(loser,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].targetKind").value("NONE"))
                .andExpect(jsonPath("$.data.items[0].caseId").doesNotExist());
    }

    private boolean raceClaim(CountDownLatch start,long worker,long id,int expected) throws InterruptedException {
        start.await();
        try {
            service.decide(user(worker,"WORKER"),id,"claim",new Decision(expected,null,null,null));
            return true;
        } catch (BizException ex) {
            return false;
        }
    }

    /** 旧班未接管立即失权，新班扫描后重新开放；交接未超期独占，超期回当前双岗。 */
    @Test
    void shiftAndHandoverBoundariesKeepOnlyAuthorizedDutyWorkers() throws Exception {
        roster("07:00","08:10",201,202);
        roster("08:10","09:00",202,203);
        long id = submit("A","E1","待核查");
        poller.runRoutes();
        time.advance(600);
        mvc.perform(get(ADMIN + "/{id}",id).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN + "/{id}",id).with(as(202,"WORKER"))).andExpect(status().isForbidden());
        poller.runDuty();
        mvc.perform(get(ADMIN + "/{id}",id).with(as(202,"WORKER"))).andExpect(status().isOk());
        mvc.perform(get(ADMIN + "/{id}",id).with(as(203,"WORKER"))).andExpect(status().isForbidden());
        service.decide(user(101,"ADMIN"),id,"handover",new Decision(version(id),null,"临时交接","201"));
        mvc.perform(get(ADMIN + "/{id}",id).with(as(201,"WORKER"))).andExpect(status().isOk());
        mvc.perform(get(ADMIN + "/{id}",id).with(as(202,"WORKER"))).andExpect(status().isForbidden());
        time.advance(120);
        mvc.perform(get(ADMIN + "/{id}",id).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        poller.runDuty();
        assertThat(state(id)).isEqualTo("UNCLAIMED");
        for (long worker : List.of(202L,203L)) {
            mvc.perform(get(ADMIN + "/{id}",id).with(as(worker,"WORKER"))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.incident.actions[0]").value("claim"));
        }
    }

    /** 大量不属于本人的险情不能占用本人的50条分页配额。 */
    @Test
    void dutyScopeFiltersBeforePaging() throws Exception {
        roster("07:00","09:00",201,202);
        long id = submit("A","E1","本人当前值班任务");
        poller.runRoutes();
        // 先经实际登记限流建立被测事件，再补互不相关的历史合成数据，不能绕过生产限流。
        for (int index = 0; index < 51; index++) {
            long unrelated = ordinary("其他事件 " + index);
            db.update("""
                    INSERT INTO emergency_case(ticket_id,reporter,active_ticket,phase,summary,workflow_mode,duty_state,
                        owner_id,claimed_by,created_at) VALUES (?,301,?,'REVIEW','','PRODUCTION','CLAIMED',203,203,?)
                    """,unrelated,unrelated,Timestamp.from(time.instant()));
        }
        mvc.perform(get("/api/worker/me/emergencies").with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(Long.toString(id)));
    }

    /** 优先派单保持容量与技能校验，接管不要求维修技能、签到或派单档案。 */
    @Test
    void hazardPriorityAndClaimConcurrency() throws Exception {
        roster("07:00","09:00",201,202);
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(202,1,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(202,10)");
        long early = ordinary("早普通单");
        time.advance(1);mockHazard();
        long id = submit("A","E1","迟到险情");poller.runRoutes();
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?",Long.class,ticket(id))).isEqualTo(202L);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?",Long.class,early)).isNull();
        int version = version(id);
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        java.util.concurrent.Callable<Boolean> claim = () -> {
            start.await();
            try {
                service.decide(user(201,"WORKER"),id,"claim",new Decision(version,null,null,null));
                return true;
            } catch (BizException ex) { return false; }
        };
        try {
            var a=pool.submit(claim);var b=pool.submit(claim);start.countDown();
            assertThat(List.of(a.get(),b.get())).containsExactlyInAnyOrder(true,false);
        } finally {pool.shutdownNow();}
        assertThat(state(id)).isEqualTo("CLAIMED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_worker_profile WHERE worker_id=201",Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket WHERE assignee_id=202",Integer.class)).isEqualTo(1);
        service.decide(user(101,"ADMIN"),id,"correct",new Decision(version(id),null,"误判纠正",null));
        assertThat(phase(id)).isEqualTo("REVIEW");
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?",Long.class,ticket(id))).isEqualTo(202L);
    }

    /** 两个模型工作线程被阻塞时第三个事件硬截止仍独立进入人工。 */
    @Test
    void hardDeadlineIndependentOfBusyModelExecutor() throws Exception {
        var started = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        var finished = new CountDownLatch(2);
        org.mockito.Mockito.doAnswer(invocation -> {
            started.countDown();
            try {
                release.await(5,java.util.concurrent.TimeUnit.SECONDS);
                return new Result("HAZARD","迟到模型结果");
            } finally {
                finished.countDown();
            }
        }).when(classifier).classify(anyString(),anyString());
        long first=submit("A","E1","第一个");
        long second=submit("B","E2","第二个");
        long third=submit("C","E3","第三个");
        try {
            poller.runAsyncRoutes();
            assertThat(started.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            time.advance(6);
            poller.runDuty();
            assertThat(List.of(phase(first),phase(second),phase(third))).containsOnly("REVIEW");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE event_type='EMERGENCY_UNCLAIMED'",
                    Integer.class)).isEqualTo(3);
        } finally {
            release.countDown();
            assertThat(finished.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        }
    }

    /** 人工恢复原始 FIFO，并明确拒绝同事件新位置和附报新增附件。 */
    @Test
    void manualReleasePreservesOriginalQueueAndLocation() throws Exception {
        long id=submit("A","E1","需人工核查");
        long ticket=ticket(id);
        var original=db.queryForObject("SELECT created_at FROM ticket WHERE id=?",java.sql.Timestamp.class,ticket);
        time.advance(1);
        long later=ordinary("晚普通单");
        var changed = new LinkedHashMap<>(form("新地址","HIGH")); changed.put("room","202");
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","B").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("eventKey","E1","urgentConfirmed",true,"form",changed))))
                .andExpect(status().isConflict());
        var attached = new LinkedHashMap<>(form("附报","HIGH")); attached.put("fileIds",List.of(99L));
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","C").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("eventKey","E1","urgentConfirmed",true,"form",attached))))
                .andExpect(status().isBadRequest());
        poller.runRoutes();
        service.decide(user(101,"ADMIN"),id,"review",new Decision(version(id),"NORMAL",null,null));
        mvc.perform(get(ADMIN).with(as(101,"ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        assertThat(job(ticket)).isEqualTo("READY");
        assertThat(db.queryForObject("SELECT created_at FROM ticket WHERE id=?",java.sql.Timestamp.class,ticket)).isEqualTo(original);
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(202,1,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(202,10)");
        delivery.runBatch();
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?",Long.class,ticket)).isEqualTo(202L);
        assertThat(db.queryForObject("SELECT assignee_id FROM ticket WHERE id=?",Long.class,later)).isNull();
    }

    /** 未启用模型时人工确认险情同样触发正式优先资格与主备通知，结案取消待落箱提醒。 */
    @Test
    void humanConfirmationRaisesAlertAndStopsNoticesOnClose() throws Exception {
        roster("07:00","09:00",201,202);
        long id=submit("A","E1","需人工核实");
        poller.runRoutes();
        assertThat(phase(id)).isEqualTo("REVIEW");
        assertThat(job(ticket(id))).isEqualTo("HOLD");
        assertThat(((Map<?,?>)service.detail(user(101,"ADMIN"),id).get("incident")).get("confirmed")).isEqualTo(false);
        mvc.perform(post(ADMIN + "/{id}/review",id).with(as(101,"ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("version",version(id),"outcome","HAZARD"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.confirmed").value(true));
        assertThat(((Map<?,?>)service.detail(user(101,"ADMIN"),id).get("incident")).get("confirmed")).isEqualTo(true);
        assertThat(phase(id)).isEqualTo("ALERT");
        assertThat(priority(ticket(id))).isEqualTo(1);
        assertThat(job(ticket(id))).isEqualTo("READY");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND event_type='EMERGENCY_PRIMARY'",
                Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND event_type='EMERGENCY_SUPPLEMENT'",
                Integer.class,id)).isEqualTo(1);
        service.decide(user(101,"ADMIN"),id,"review",new Decision(version(id),"RESOLVED","确认已处理",null));
        assertThat(state(id)).isEqualTo("CLOSED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND state='READY'",
                Integer.class,id)).isZero();
    }

    /** 模型疑似允许核查，确认后的工单与异常排除均出现在正确的队列视图。 */
    @Test
    void suspectedAlertsCanBeVerifiedAndShowActualDispatch() throws Exception {
        roster("07:00","09:00",201,202);
        long confirmed = submit("A","E1","现场冒烟");
        service.consume(service.claimRoute(confirmed),new Result("HAZARD","疑似线路发热"));
        long cleared = submit("B","E2","现场临时异响");
        service.consume(service.claimRoute(cleared),new Result("HAZARD","疑似机械故障"));
        long pending = submit("C","E3","待人工判断");
        service.consume(service.claimRoute(pending),new Result("REVIEW","证据不足"));
        submit("D","E3","现场出现新情况");
        mvc.perform(get(ADMIN + "/{id}",pending).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.summary").value("有新增现场信息，待核查"))
                .andExpect(jsonPath("$.data.incident.aiSummary").value("证据不足"))
                .andExpect(jsonPath("$.data.incident.aiSummaryStale").value(true));
        int priorVersion = version(confirmed);
        service.decide(user(101,"ADMIN"),confirmed,"review",new Decision(priorVersion,"HAZARD","  ",null));
        mvc.perform(post(ADMIN + "/{id}/review",confirmed).with(as(101,"ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new Decision(priorVersion,"NORMAL",null,null))))
                .andExpect(status().isConflict());
        mvc.perform(post(ADMIN + "/{id}/review",confirmed).with(as(101,"ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new Decision(version(confirmed),"HAZARD",null,null))))
                .andExpect(status().isConflict());
        mvc.perform(post(ADMIN + "/{id}/review",confirmed).with(as(101,"ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new Decision(version(confirmed),"RESOLVED",null,null))))
                .andExpect(status().isBadRequest());
        service.decide(user(101,"ADMIN"),cleared,"review",new Decision(version(cleared),"NORMAL",null,null));
        assertThat(priority(ticket(cleared))).isZero();
        assertThat(job(ticket(cleared))).isEqualTo("READY");
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(202,1,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(202,10)");
        delivery.runBatch();
        mvc.perform(get(ADMIN).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value(Long.toString(pending)))
                .andExpect(jsonPath("$.data[1].id").value(Long.toString(confirmed)))
                .andExpect(jsonPath("$.data[1].confirmed").value(true))
                .andExpect(jsonPath("$.data[1].building").value("图书馆"))
                .andExpect(jsonPath("$.data[1].room").value("201"))
                .andExpect(jsonPath("$.data[1].createdAt").isNotEmpty())
                .andExpect(jsonPath("$.data[1].descriptionExcerpt").value("现场冒烟"))
                .andExpect(jsonPath("$.data[1].ticketStatus").value("ASSIGNED"))
                .andExpect(jsonPath("$.data[1].jobState").value("DONE"));
        mvc.perform(get(ADMIN + "/{id}",confirmed).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.aiSummary").value("疑似线路发热"))
                .andExpect(jsonPath("$.data.ticket.assigneeName").value("测试202"))
                .andExpect(jsonPath("$.data.ticket.assignedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.ticket.description").value("现场冒烟"))
                .andExpect(jsonPath("$.data.descriptions[0]").value("现场冒烟"));
        db.update("UPDATE emergency_case SET summary='人工核实为险情' WHERE id=?",confirmed);
        mvc.perform(get(ADMIN + "/{id}",confirmed).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.confirmed").value(true))
                .andExpect(jsonPath("$.data.incident.aiSummary").isEmpty());
    }

    /** 详情照片沿用附件权限，当前险情责任与实际维修分配分别判断。 */
    @Test
    void photosRequireExistingAttachmentPermission() throws Exception {
        roster("07:00","09:00",201,202);
        var part = new MockMultipartFile("file","现场.png","image/png",
                java.util.HexFormat.of().parseHex("89504e470d0a1a0a"));
        var uploaded = mvc.perform(multipart("/api/files").file(part).with(as(301,"REPORTER")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long file = json.readTree(uploaded).at("/data/id").asLong();
        var form = new LinkedHashMap<>(form("现场有照片","HIGH"));
        form.put("fileIds",List.of(file));
        var submitted = mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("eventKey","E1","urgentConfirmed",true,"form",form))))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        long incident = json.readTree(submitted).at("/data/id").asLong();
        poller.runRoutes();
        String url = "/api/files/" + file;
        mvc.perform(get(ADMIN + "/{id}",incident).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photos[0].id").value(Long.toString(file)))
                .andExpect(jsonPath("$.data.photos[0].url").value(url))
                .andExpect(jsonPath("$.data.photos[0].name").value("现场.png"));
        mvc.perform(get(url).with(as(101,"ADMIN"))).andExpect(status().isOk());
        mvc.perform(get(ADMIN + "/{id}",incident).with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photos").isEmpty());
        mvc.perform(get(url).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        service.decide(user(101,"ADMIN"),incident,"review",new Decision(version(incident),"HAZARD",null,null));
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(201,1,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(201,10)");
        delivery.runBatch();
        mvc.perform(get(ADMIN + "/{id}",incident).with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photos[0].url").value(url));
        mvc.perform(get(url).with(as(201,"WORKER"))).andExpect(status().isOk());
        mvc.perform(get(ADMIN + "/{id}",incident).with(as(202,"WORKER"))).andExpect(status().isForbidden());
    }

    /** 补报内容全部持久化，但相近时间重复通知合并；已落箱后新内容恢复未读。 */
    @Test
    void supplementFloodCoalescesNoticesButKeepsAllEvidence() throws Exception {
        long id=submit("A","E1","异常");
        poller.runRoutes();
        submit("B","E1","异常出现烟味");
        submit("C","E1","异常出现轻微烟味");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report WHERE case_id=?",Integer.class,id)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND event_type='EMERGENCY_SUPPLEMENT'",
                Integer.class,id)).isEqualTo(1);
        delivery.runBatch();
        db.update("UPDATE notification SET read_at=CURRENT_TIMESTAMP WHERE emergency_case_id=? AND event_type='EMERGENCY_SUPPLEMENT'",id);
        submit("D","E1","冒烟加重");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification WHERE emergency_case_id=? AND event_type='EMERGENCY_SUPPLEMENT' AND read_at IS NULL",
                Integer.class,id)).isEqualTo(1);
        time.advance(31);
        submit("E","E1","新的现场危险");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report WHERE case_id=?",Integer.class,id)).isEqualTo(5);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=? AND event_type='EMERGENCY_SUPPLEMENT'",
                Integer.class,id)).isEqualTo(2);
        mvc.perform(get(ADMIN + "/notifications").with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unread").value(2));
        mvc.perform(get(ADMIN + "/notifications").with(as(301,"REPORTER"))).andExpect(status().isForbidden());
    }

    /** 历史演练唯一键冲突明确拒绝，不将旧事件静默转为正式。 */
    @Test
    void legacyIsolation() throws Exception {
        long ticket = ordinary("历史工单");
        db.update("""
                INSERT INTO emergency_case(ticket_id,reporter,active_key,active_ticket,phase,summary,created_at)
                VALUES (?,301,'LEGACY',?,'ROUTING','',CURRENT_TIMESTAMP)
                """,ticket,ticket);
        long legacy = db.queryForObject("SELECT id FROM emergency_case WHERE active_ticket=?",Long.class,ticket);
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","L").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("urgentConfirmed",true,"eventKey","NEW","ticketId",Long.toString(ticket),
                        "description","新险情")))).andExpect(status().isConflict());
        mvc.perform(get(ADMIN + "/{id}",legacy).with(as(101,"ADMIN"))).andExpect(status().isNotFound());
        poller.runRoutes();
        assertThat(phase(legacy)).isEqualTo("ROUTING");
        assertThat(job(ticket)).isEqualTo("READY");
    }

    private void readyWorker() {
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(202,1,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(202,10)");
    }

    private int taskVersion(long ticket) {
        return db.queryForObject("SELECT version FROM ticket WHERE id=?",Integer.class,ticket);
    }

    private String taskState(long ticket) {
        return db.queryForObject("SELECT status FROM ticket WHERE id=?",String.class,ticket);
    }

    private Map<String,Object> completion(long ticket,long incident,boolean cleared) {
        return Map.of("version",taskVersion(ticket),"dangerCleared",cleared,
                "caseId",Long.toString(incident),"caseVersion",version(incident));
    }

    private org.springframework.test.web.servlet.ResultActions complete(long ticket,long worker,String role,
            Map<String,Object> body) throws Exception {
        return mvc.perform(post("/api/worker/tasks/{id}/complete",ticket).with(as(worker,role))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)));
    }

    /** 普通工单进入待确认、释放容量并发送一次持久回执；权限不能由协作者或管理员冒充。 */
    @Test
    void ordinaryCompletionReleasesCapacityAndIsIdempotent() throws Exception {
        readyWorker();
        long first=ordinary("第一张工单"), second=ordinary("第二张工单");
        delivery.runBatch();
        assertThat(taskState(first)).isEqualTo("ASSIGNED");
        assertThat(taskState(second)).isEqualTo("PENDING");
        var request=Map.<String,Object>of("version",taskVersion(first));
        complete(first,201,"WORKER",request).andExpect(status().isForbidden());
        complete(first,101,"ADMIN",request).andExpect(status().isForbidden());
        complete(first,301,"REPORTER",request).andExpect(status().isForbidden());
        db.update("INSERT INTO ticket_collaborator(ticket_id,worker_id) VALUES (?,201)",first);
        complete(first,201,"WORKER",request).andExpect(status().isForbidden());
        db.update("INSERT INTO user_role(user_id,role_id) SELECT 202,id FROM `role` WHERE code='ADMIN'");
        complete(first,202,"WORKER",request).andExpect(status().isForbidden());
        db.update("DELETE FROM user_role WHERE user_id=202 AND role_id=(SELECT id FROM `role` WHERE code='ADMIN')");
        complete(first,202,"WORKER",request).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_CONFIRM"));
        complete(first,202,"WORKER",request).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT completed_at FROM ticket WHERE id=?",java.sql.Timestamp.class,first)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE ticket_id=? AND event_type='REPAIR_COMPLETED'",
                Integer.class,first)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_log WHERE ticket_id=? AND action='REPAIR_COMPLETED'",
                Integer.class,first)).isEqualTo(1);
        delivery.runBatch();
        assertThat(taskState(second)).isEqualTo("ASSIGNED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification WHERE ticket_id=? AND receiver_user_id=301 AND event_type='REPAIR_COMPLETED'",
                Integer.class,first)).isEqualTo(1);
    }

    /** 只允许原维修人完工，旧险情版本或选择不改变本次关闭的业务含义。 */
    @Test
    void confirmedHazardClosesWithRepairAndRetainsVerificationHistory() throws Exception {
        readyWorker();
        roster("07:00","09:00",201,203);
        mockHazard();
        long id=submit("A","E1","合成险情"); poller.runRoutes(); delivery.runBatch();
        long ticket=ticket(id);
        assertThat(taskState(ticket)).isEqualTo("ASSIGNED");
        service.decide(user(101,"ADMIN"),id,"review",new Decision(version(id),"HAZARD","原核查记录",null));
        var old=new LinkedHashMap<>(completion(ticket,id,true));
        old.put("repairNote","维修已完成");
        old.put("photoIds",List.of());
        complete(ticket,201,"WORKER",old).andExpect(status().isForbidden());
        submit("B","E1","补充现场信息");
        assertThat(taskVersion(ticket)).isEqualTo(old.get("version"));
        assertThat(version(id)).isNotEqualTo(old.get("caseVersion"));
        var staleTask=new LinkedHashMap<>(old);
        staleTask.put("version",taskVersion(ticket)-1);
        complete(ticket,202,"WORKER",staleTask).andExpect(status().isConflict());
        var invalidNote=new LinkedHashMap<>(old);
        invalidNote.put("repairNote","x".repeat(501));
        complete(ticket,202,"WORKER",invalidNote).andExpect(status().isBadRequest());
        assertThat(taskState(ticket)).isEqualTo("ASSIGNED");
        assertThat(phase(id)).isEqualTo("ALERT");
        mvc.perform(get("/api/worker/tasks").with(as(202,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.items[0].emergencyCaseId").value(Long.toString(id)))
                .andExpect(jsonPath("$.data.result.items[0].emergencyPhase").value("ALERT"));
        complete(ticket,202,"WORKER",old).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.emergencyPhase").value("NONE"));
        complete(ticket,202,"WORKER",old).andExpect(status().isOk());
        var changed=new LinkedHashMap<>(old);
        changed.put("repairNote","不能修改既有维修记录");
        complete(ticket,202,"WORKER",changed).andExpect(status().isConflict());
        assertRepairClosed(ticket,id);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_log WHERE case_id=? AND action='CONFIRM'",
                Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_report WHERE case_id=?",Integer.class,id)).isEqualTo(2);
        mvc.perform(get(ADMIN + "/{id}",id).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incident.phase").value("CLOSED_BY_REPAIR"))
                .andExpect(jsonPath("$.data.incident.dutyState").value("CLOSED"))
                .andExpect(jsonPath("$.data.incident.confirmed").value(false))
                .andExpect(jsonPath("$.data.incident.actions.length()").value(0))
                .andExpect(jsonPath("$.data.history[0].action").value("CLOSE_WITH_REPAIR"));
    }

    /** 完工关闭只记录业务原因，不增加人工核实；自动确认与评价期限保持原规则。 */
    @Test
    void unverifiedAlertClosesRegardlessOfLegacyFlagAndAutomaticAcceptanceStillWorks() throws Exception {
        readyWorker(); mockHazard(); roster("07:00","09:00",201,202);
        long id=submit("A","E1","合成险情"); poller.runRoutes(); delivery.runBatch();
        long ticket=ticket(id);
        service.decide(user(201,"WORKER"),id,"claim",new Decision(version(id),null,null,null));
        var dutySnapshot=db.queryForMap("""
                SELECT primary_id,backup_id,shift_id,shift_version,shift_start FROM emergency_case WHERE id=?
                """,id);
        assertThat(dutySnapshot.values()).doesNotContainNull();
        var original=new LinkedHashMap<>(completion(ticket,id,false));
        original.put("repairNote","维修记录");
        original.put("photoIds",List.of());
        complete(ticket,202,"WORKER",original).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.emergencyPhase").value("NONE"));
        var replay=new LinkedHashMap<>(original); replay.put("dangerCleared",true);
        complete(ticket,202,"WORKER",replay).andExpect(status().isOk());
        assertRepairClosed(ticket,id);
        assertThat(db.queryForMap("""
                SELECT primary_id,backup_id,shift_id,shift_version,shift_start FROM emergency_case WHERE id=?
                """,id)).isEqualTo(dutySnapshot);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_log WHERE case_id=? AND action='CONFIRM'",
                Integer.class,id)).isZero();
        mvc.perform(get(ADMIN + "/{id}",id).with(as(201,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN).with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get("/api/worker/me/emergencies").with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        var closedCase=db.queryForMap("SELECT * FROM emergency_case WHERE id=?",id);
        var notices=db.queryForList("SELECT * FROM dispatch_event WHERE emergency_case_id=?",id);
        time.advance(360L * 60 * 60);
        assertThat(acceptance.confirmExpired()).isEqualTo(1);
        assertThat(acceptance.confirmExpired()).isZero();
        assertThat(taskState(ticket)).isEqualTo("COMPLETED");
        assertThat(db.queryForMap("SELECT * FROM emergency_case WHERE id=?",id)).isEqualTo(closedCase);
        assertThat(db.queryForList("SELECT * FROM dispatch_event WHERE emergency_case_id=?",id))
                .containsExactlyInAnyOrderElementsOf(notices);
        mvc.perform(get("/api/tickets?scope=mine&bucket=active&status=PENDING_REVIEW").with(as(301,"REPORTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.items[0].id").value(Long.toString(ticket)))
                .andExpect(jsonPath("$.data.result.items[0].pendingReview").value(true))
                .andExpect(jsonPath("$.data.result.items[0].emergencyPhase").doesNotExist());
        time.advance(72L * 60 * 60);
        mvc.perform(get("/api/tickets?scope=mine&bucket=active").with(as(301,"REPORTER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(0));
        mvc.perform(get("/api/tickets?scope=mine&bucket=history").with(as(301,"REPORTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.items[0].id").value(Long.toString(ticket)))
                .andExpect(jsonPath("$.data.result.items[0].pendingReview").value(false));
    }

    /** 同次完工终止活跃键与租约、不新增虚假核查/解除历史。 */
    private void assertRepairClosed(long ticket,long id) {
        assertThat(taskState(ticket)).isEqualTo("PENDING_CONFIRM");
        assertThat(phase(id)).isEqualTo("CLOSED_BY_REPAIR");
        assertThat(state(id)).isEqualTo("CLOSED");
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM emergency_case WHERE id=? AND active_ticket IS NULL AND active_key IS NULL
                AND owner_id IS NULL AND claimed_by IS NULL
                AND deadline IS NULL AND reminder_at IS NULL AND route_claim_token IS NULL AND route_lease_until IS NULL
                """,Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM emergency_log WHERE case_id=? AND action='CLOSE_WITH_REPAIR' AND actor=202
                """,Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=?
                AND state IN ('READY','CLAIMED','PUBLISHED','FAILED')
                """,Integer.class,id)).isZero();
    }

    private long escalateExisting(long ticket,String key) throws Exception {
        var result=mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key",key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("urgentConfirmed",true,
                        "eventKey",key,"ticketId",Long.toString(ticket),"description","补充现场危险"))))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        return json.readTree(result).at("/data/id").asLong();
    }

    /** 完工同样结束路由与待核查事件；旧模型回调不能重新开启事件。 */
    @Test
    void routingAndReviewCloseWithRepairAndLateCallbacksDoNotReviveThem() throws Exception {
        readyWorker();
        long first=ordinary("已经派单"), second=ordinary("第二张工单");
        delivery.runBatch();
        long routing=escalateExisting(first,"E1");
        var lease=service.claimRoute(routing);
        assertThat(lease).isNotNull();
        complete(first,202,"WORKER",Map.of("version",taskVersion(first))).andExpect(status().isOk());
        assertRepairClosed(first,routing);
        service.consume(lease,new Result("HAZARD","迟到结果"));
        service.expireRoute(routing);
        assertThat(service.claimRoute(routing)).isNull();
        assertRepairClosed(first,routing);
        delivery.runBatch();
        long review=escalateExisting(second,"E2"); poller.runRoutes();
        assertThat(phase(review)).isEqualTo("REVIEW");
        complete(second,202,"WORKER",Map.of("version",taskVersion(second))).andExpect(status().isOk());
        assertRepairClosed(second,review);
        service.advanceDuty(review);
        assertRepairClosed(second,review);
    }

    /** 原请求仍可只读重放；完工后不收新补充，报修人打回后开启新的险情轮次。 */
    @Test
    void reworkAllowsNewIncidentWithoutReopeningHistory() throws Exception {
        readyWorker();
        long ticket=ordinary("已派维修");
        delivery.runBatch();
        long id=escalateExisting(ticket,"E1");
        complete(ticket,202,"WORKER",Map.of("version",taskVersion(ticket))).andExpect(status().isOk());
        assertRepairClosed(ticket,id);
        assertThat(escalateExisting(ticket,"E1")).isEqualTo(id);
        mvc.perform(post(API).with(as(301,"REPORTER")).header("Idempotency-Key","E2")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of(
                        "urgentConfirmed",true,"eventKey","E1","ticketId",Long.toString(ticket),
                        "description","完工后提交补充")))).andExpect(status().isForbidden());
        mvc.perform(multipart("/api/emergencies/tickets/{ticketId}/photos",ticket)
                .file(new MockMultipartFile("file","repair.png","image/png",PNG))
                .with(as(301,"REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/tickets/{id}/rework",ticket).with(as(301,"REPORTER"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of(
                        "version",taskVersion(ticket),"reason","报修人要求返工","photoIds",List.of()))))
                .andExpect(status().isOk());
        assertThat(taskState(ticket)).isEqualTo("PROCESSING");
        long next=escalateExisting(ticket,"E3");
        assertThat(next).isNotEqualTo(id);
        assertThat(phase(next)).isEqualTo("ROUTING");
        assertThat(phase(id)).isEqualTo("CLOSED_BY_REPAIR");
    }

    /** 并发重复完成只产生一条维修/险情审计；模拟告警不会被正式完成路径关闭。 */
    @Test
    void concurrentCompletionAndHistoricalIsolation() throws Exception {
        readyWorker(); mockHazard();
        long id=submit("A","E1","合成险情"); poller.runRoutes(); delivery.runBatch();
        long ticket=ticket(id);
        var request=completion(ticket,id,true);
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(() -> { start.await(); return complete(ticket,202,"WORKER",request)
                    .andReturn().getResponse().getStatus(); });
            var b=pool.submit(() -> { start.await(); return complete(ticket,202,"WORKER",request)
                    .andReturn().getResponse().getStatus(); });
            start.countDown();
            assertThat(List.of(a.get(10,java.util.concurrent.TimeUnit.SECONDS),b.get(10,java.util.concurrent.TimeUnit.SECONDS)))
                    .containsOnly(200);
        } finally {pool.shutdownNow();}
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_log WHERE case_id=? AND action='CLOSE_WITH_REPAIR'",
                Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_log WHERE ticket_id=? AND action='REPAIR_COMPLETED'",
                Integer.class,ticket)).isEqualTo(1);
        long legacy=ordinary("历史模拟关联"); delivery.runBatch();
        db.update("""
                INSERT INTO emergency_case(ticket_id,reporter,active_key,active_ticket,phase,summary,created_at)
                VALUES (?,301,'OLD',?,'ALERT','历史模拟',CURRENT_TIMESTAMP)
                """,legacy,legacy);
        complete(legacy,202,"WORKER",Map.of("version",taskVersion(legacy))).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT phase FROM emergency_case WHERE active_ticket=?",String.class,legacy))
                .isEqualTo("ALERT");
    }

    /** 新急报与完成并发：无事件路径只在票锁内普通复查，不锁反向事件，也不吞新危险。 */
    @Test
    void concurrentRegistrationAndCompletionDoNotDeadlock() throws Exception {
        readyWorker();
        long ticket=ordinary("并发新险情"); delivery.runBatch();
        var request=Map.<String,Object>of("version",taskVersion(ticket));
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(() -> { start.await(); return complete(ticket,202,"WORKER",request)
                    .andReturn().getResponse().getStatus(); });
            var b=pool.submit(() -> { start.await(); return mvc.perform(post(API).with(as(301,"REPORTER"))
                    .header("Idempotency-Key","RACE").contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(Map.of("eventKey","RACE","urgentConfirmed",true,
                            "ticketId",Long.toString(ticket),"description","并发新危险"))))
                    .andReturn().getResponse().getStatus(); });
            start.countDown();
            int finished=a.get(10,java.util.concurrent.TimeUnit.SECONDS);
            int registered=b.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(finished).isIn(200,409);
            assertThat(registered).isIn(202,403);
            if (registered == 202) {
                long incident=db.queryForObject("SELECT id FROM emergency_case WHERE ticket_id=?",Long.class,ticket);
                if (finished == 409) {
                    assertThat(taskState(ticket)).isEqualTo("ASSIGNED");
                    assertThat(phase(incident)).isEqualTo("ROUTING");
                    complete(ticket,202,"WORKER",request).andExpect(status().isOk());
                }
                assertRepairClosed(ticket,incident);
            } else {
                assertThat(finished).isEqualTo(200);
                assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_case WHERE ticket_id=?",Integer.class,ticket))
                        .isZero();
            }
        } finally {pool.shutdownNow();}
    }
}

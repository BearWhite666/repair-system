package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyDutyModels.Command;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.service.DispatchDelivery;
import edu.campus.repair.service.EmergencyDutyService;
import edu.campus.repair.service.EmergencyNoticeChannel.Kind;
import edu.campus.repair.service.EmergencyNoticeQueue;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 正式排班入口及站内 outbox 的独立 H2 测试，不启用模拟险情或外部服务。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:emergency_duty;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "dispatch.scheduler.enabled=false", "app.dev-seed.enabled=false", "report.ai.url="
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmergencyDutyControllerTest {
    private static final String PATH = "/api/admin/dispatch/duty";
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate db;
    @Autowired private EmergencyDutyService duty;
    @Autowired private EmergencyNoticeQueue notices;
    @Autowired private DispatchDelivery delivery;
    @Autowired private TransactionTemplate transactions;

    /** 测试使用带角色的合成账号，无维修技能、签到或负载档案。 */
    @BeforeEach
    void seed() {
        for (String table : List.of("emergency_sim_inbox", "emergency_log", "emergency_report",
                "notification", "dispatch_event", "emergency_case", "dispatch_record", "dispatch_job",
                "ticket_log", "file_attachment", "ticket", "emergency_duty_shift", "dispatch_worker_building",
                "dispatch_worker_skill", "dispatch_worker_profile", "audit_log", "user_role", "user_profile",
                "category", "user_account", "user_building_option")) {
            db.update("DELETE FROM " + table);
        }
        account(101, "ADMIN", true);
        account(201, "WORKER", true);
        account(202, "WORKER", true);
        account(203, "WORKER", false);
        account(301, "REPORTER", true);
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
    }

    private void account(long id, String role, boolean active) {
        db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(?,?,?,?)",
                id, "duty-" + id, "unused", active ? "ACTIVE" : "DISABLED");
        db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)",
                id, "测试" + id, Long.toString(20269121000000L + id));
        if (db.queryForObject("SELECT COUNT(*) FROM `role` WHERE code=?", Integer.class, role) == 0) {
            db.update("INSERT INTO `role`(code,name) VALUES(?,?)", role, role);
        }
        db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM `role` WHERE code=?", id, role);
    }

    private static CurrentUser user(long id, String role) {
        return new CurrentUser(id, "test", "测试", List.of(role), List.of(), false);
    }

    private static RequestPostProcessor as(long id, String role) {
        return authentication(new UsernamePasswordAuthenticationToken(user(id, role), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private static Command shift(int day, String start, String end, long primary, long backup,
                                 boolean enabled, Integer version) {
        return new Command(List.of(day), start, end, Long.toString(primary), Long.toString(backup), enabled, version);
    }

    private String create(Command command) throws Exception {
        String response = mvc.perform(post(PATH).with(as(101, "ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(command))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).at("/data/id").asText();
    }

    /** 权限、有效名单和真实缺班区间。 */
    @Test
    void permissionsAndGapReporting() throws Exception {
        mvc.perform(get(PATH).with(as(201, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(PATH + "/workers").with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get(PATH).with(as(101, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gaps.length()").value(7));
        for (Command bad : List.of(shift(1,"08:00","12:00",201,201,true,null),
                shift(1,"08:00","12:00",201,203,true,null), shift(1,"08:00","08:00",201,202,true,null),
                shift(1,"24:00","12:00",201,202,true,null), shift(0,"08:00","12:00",201,202,true,null))) {
            mvc.perform(post(PATH).with(as(101,"ADMIN")).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(bad))).andExpect(status().isBadRequest());
        }
        create(shift(1,"08:00","12:00",201,202,true,null));
        mvc.perform(get(PATH).with(as(101,"ADMIN")).param("day","2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0)).andExpect(jsonPath("$.data.gaps.length()").value(8));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_worker_profile", Integer.class)).isZero();
    }

    /** 跨周重叠、相邻边界、无效版本及动态资格。 */
    @Test
    void overnightOverlapVersionAndCurrentRoster() throws Exception {
        String id = create(shift(7,"23:00","02:00",201,202,true,null));
        mvc.perform(post(PATH).with(as(101,"ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(shift(1,"01:00","03:00",201,202,true,null))))
                .andExpect(status().isConflict());
        create(shift(1,"02:00","03:00",201,202,true,null));
        Instant inside = Instant.parse("2026-12-20T17:00:00Z");
        assertThat(duty.current(inside).primaryId()).isEqualTo(201L);
        assertThat(duty.current(inside).backupId()).isEqualTo(202L);
        db.update("UPDATE user_account SET status='DISABLED' WHERE id=201");
        assertThat(duty.current(inside).primaryId()).isNull();
        assertThat(duty.current(inside).backupId()).isEqualTo(202L);
        mvc.perform(put(PATH + "/{id}",id).with(as(101,"ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(shift(7,"23:00","02:00",201,202,false,1))))
                .andExpect(status().isConflict());
        mvc.perform(put(PATH + "/{id}",id).with(as(101,"ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(shift(7,"23:00","02:00",201,202,false,0))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.enabled").value(false));
        assertThat(duty.current(inside)).isNull();
    }

    /** 两个并发重叠班次只有一个成功。 */
    @Test
    void concurrentScheduleWrites() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        java.util.concurrent.Callable<Boolean> save = () -> {
            start.await();
            try {
                duty.save(user(101,"ADMIN"), null, shift(4,"09:00","10:00",201,202,true,null));
                return true;
            } catch (BizException ex) {
                return false;
            }
        };
        try {
            var a = pool.submit(save);
            var b = pool.submit(save);
            start.countDown();
            assertThat(List.of(a.get(),b.get())).containsExactlyInAnyOrder(true,false);
        } finally {
            pool.shutdownNow();
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_duty_shift", Integer.class)).isEqualTo(1);
    }

    /** 正式通知去重、正确 caseId、真实站内落箱与读取不接管。 */
    @Test
    void notificationOutboxIsScopedAndIdempotent() throws Exception {
        String form = "{\"description\":\"测试照明\",\"categoryId\":10,\"building\":\"图书馆\",\"room\":\"201\",\"priority\":\"NORMAL\",\"fileIds\":[]}";
        String response = mvc.perform(post("/api/reports").with(as(301,"REPORTER")).contentType(MediaType.APPLICATION_JSON)
                        .content(form)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long ticket = json.readTree(response).at("/data/id").asLong();
        db.update("UPDATE dispatch_job SET state='HOLD' WHERE ticket_id=?",ticket);
        // 真实当前班次快照和未过期截止，不能从孤立旧 owner 字段伪造正式接管权限。
        duty.save(user(101,"ADMIN"),null,new Command(List.of(1,2,3,4,5,6,7),"00:00","12:00","201","202",true,null));
        duty.save(user(101,"ADMIN"),null,new Command(List.of(1,2,3,4,5,6,7),"12:00","00:00","201","202",true,null));
        Instant now = Instant.now();
        var roster = duty.current(now);
        db.update("""
                INSERT INTO emergency_case(ticket_id,reporter,active_ticket,phase,summary,workflow_mode,duty_state,
                    primary_id,backup_id,owner_id,created_at,deadline,shift_id,shift_version,shift_start)
                VALUES (?,301,?,'REVIEW','','PRODUCTION','PRIMARY',201,202,201,CURRENT_TIMESTAMP,?,?,?,?)
                """,ticket,ticket,java.sql.Timestamp.from(now.plusSeconds(120)),roster.shiftId(),roster.shiftVersion(),
                java.sql.Timestamp.from(roster.startsAt()));
        long incident = db.queryForObject("SELECT id FROM emergency_case WHERE active_ticket=?",Long.class,ticket);
        transactions.executeWithoutResult(tx -> {
            notices.enqueue(incident,0,0,201,Kind.EMERGENCY_PRIMARY);
            notices.enqueue(incident,0,0,201,Kind.EMERGENCY_PRIMARY);
            notices.enqueue(incident,0,0,202,Kind.EMERGENCY_PRIMARY);
            // 停用班次后无人有资格接管，旧主岗通知保留事实但失去事件深链。
            db.update("UPDATE emergency_duty_shift SET enabled=FALSE");
            db.update("UPDATE emergency_case SET duty_state='UNCLAIMED',owner_id=NULL,version=1 WHERE id=?", incident);
            notices.remindAdmins(incident,1,1);
            notices.remindAdmins(incident,1,1);
        });
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE emergency_case_id=?",Integer.class,incident))
                .isEqualTo(2);
        delivery.runBatch();
        delivery.runBatch();
        mvc.perform(get("/api/notifications").with(as(201,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].type").value("EMERGENCY_PRIMARY"))
                .andExpect(jsonPath("$.data.items[0].id").exists())
                .andExpect(jsonPath("$.data.items[0].caseId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].ticketNo").doesNotExist());
        mvc.perform(get("/api/notifications").with(as(101,"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].caseId").value(Long.toString(incident)));
        mvc.perform(get("/api/notifications").with(as(202,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification WHERE emergency_case_id=?",Integer.class,incident))
                .isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM emergency_sim_inbox",Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT claimed_by FROM emergency_case WHERE id=?",Long.class,incident)).isNull();
    }
}

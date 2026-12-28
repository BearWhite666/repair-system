package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 独立事务覆盖维修完成可选资料、真实授权、逐轮返修和旧接口兼容。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:repair_evidence;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "report.storage=target/repair-evidence-test","report.ai.url=","app.dev-seed.enabled=false",
        "dispatch.scheduler.enabled=false","emergency.production.scheduler-enabled=false",
        "ticket.acceptance.scheduler-enabled=false","notification.delivery.mode=DIRECT"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RepairEvidenceTest {
    private static final long WORKER = 202;
    private static final long OTHER = 203;
    private static final long REPORTER = 301;
    private static final long ADMIN = 101;
    private static final String TASK = "/api/worker/tasks/1";
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate db;
    @Autowired private ObjectMapper json;

    /** 真实角色和两张不同工单，独立测试库无用户真实数据。 */
    @BeforeEach
    void seed() {
        for (String table : List.of("ticket_chat_read","ticket_chat_message","notification_change","notification_feed_state",
                "notification","dispatch_event","emergency_case","dispatch_record","dispatch_job","ticket_collaborator",
                "file_attachment","ticket_log","ticket","category","user_building_option","audit_log","user_role","user_account")) {
            db.update("DELETE FROM " + table);
        }
        for (var entry : Map.of(ADMIN,"ADMIN",WORKER,"WORKER",OTHER,"WORKER",REPORTER,"REPORTER",302L,"REPORTER").entrySet()) {
            long uid = entry.getKey();
            String role = entry.getValue();
            db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES (?,?,?,?)",uid,"repair-"+uid,"unused","ACTIVE");
            db.update("INSERT INTO role(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM role WHERE code=?)",role,role,role);
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?",uid,role);
        }
        db.update("INSERT INTO category(id,name) VALUES(10,'照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
        Timestamp now = Timestamp.from(Instant.now());
        for (long id=1; id<=2; id++) {
            db.update("""
                    INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,description,priority,
                      status,source,accepted,created_at,sla_deadline,assignee_id,version)
                    VALUES(?, ?, ?, 10,'A','图书馆','301','真实报修标题','故障描述','NORMAL','ASSIGNED','NONE',TRUE,?,?,202,1)
                    """,id,"RP20261227-"+String.format("%06d",id),id==1 ? REPORTER:302L,now,now);
        }
        db.update("""
                INSERT INTO dispatch_record(ticket_id,ticket_version,worker_id,mode,actor_id,rule_version,score,reason,created_at,trace_id)
                VALUES(1,1,202,'MANUAL',101,'test',0,'原派单',?,'fixture')
                """,now);
    }

    /** 只清理本隔离库真实生成的文件。 */
    @AfterEach
    void removeFiles() throws Exception {
        for (String key : db.queryForList("SELECT storage_key FROM file_attachment",String.class)) {
            if (key.matches("[0-9a-f-]{36}")) {
                java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("target/repair-evidence-test").resolve(key));
            }
        }
    }

    /** 新信息可选且按真实完成日志持久化；双方同轮读，失权原上传人拒绝。 */
    @Test
    void noteAndPhotoPersistOnceWithCurrentRoleAccess() throws Exception {
        mvc.perform(get(TASK).with(as(WORKER,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.repairEvidenceEnabled").value(true));
        String first = upload(1,1);
        String second = upload(1,1);
        mvc.perform(get("/api/files/"+first).with(as(WORKER,"WORKER"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/"+first).with(as(REPORTER,"REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/"+first).with(as(ADMIN,"ADMIN"))).andExpect(status().isForbidden());
        var command = Map.of("version",1,"repairNote","  更换灯管  ","photoIds",List.of(second,first));
        finish(command).andExpect(status().isOk());
        finish(command).andExpect(status().isOk());
        finish(Map.of("version",1,"repairNote","不同说明","photoIds",List.of(first,second))).andExpect(status().isConflict());
        finish(Map.of("version",1,"repairNote","更换灯管","photoIds",List.of(first))).andExpect(status().isConflict());
        finish(Map.of("version",1,"repairNote","更换灯管")).andExpect(status().isConflict());
        finish(Map.of("version",1,"photoIds",List.of(first,second))).andExpect(status().isConflict());
        finish(Map.of("version",1)).andExpect(status().isOk());
        assertThat(count("ticket_log","action='REPAIR_COMPLETED'")).isOne();
        assertThat(count("dispatch_event","event_type='REPAIR_COMPLETED'")).isOne();
        assertThat(count("file_attachment","stage='REPAIR' AND state='BOUND' AND repair_log_id IS NOT NULL")).isEqualTo(2);
        assertThat(db.queryForObject("SELECT repair_note FROM ticket_log",String.class)).isEqualTo("更换灯管");
        mvc.perform(get(TASK+"/timeline").with(as(WORKER,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].repairEvidence.note").value("更换灯管"))
                .andExpect(jsonPath("$.data[0].repairEvidence.photographs.length()").value(2));
        mvc.perform(get("/api/tickets/1/timeline?scope=mine").with(as(REPORTER,"REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].repairEvidence.note").value("更换灯管"))
                .andExpect(jsonPath("$.data[0].repairEvidence.photographs[0].id").value(first));
        mvc.perform(get("/api/tickets/1?scope=mine").with(as(REPORTER,"REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.repairEvidenceEnabled").value(true))
                .andExpect(jsonPath("$.data.photographs").isEmpty());
        mvc.perform(get("/api/files/"+first).with(as(REPORTER,"REPORTER"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/"+first).with(as(ADMIN,"ADMIN"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/"+first).with(as(OTHER,"WORKER"))).andExpect(status().isForbidden());
        db.update("UPDATE ticket SET assignee_id=203 WHERE id=1");
        mvc.perform(get("/api/files/"+first).with(as(WORKER,"WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get(TASK+"/timeline").with(as(WORKER,"WORKER"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/files/"+first).with(as(OTHER,"WORKER"))).andExpect(status().isOk());
    }

    /** 其他工单、其他用途、未知或重复照片全部拒绝，不产生完成或部分绑定。 */
    @Test
    void wrongPurposeAndInvalidSecondPhotoRollbackWholeCompletion() throws Exception {
        String valid = upload(1,1);
        String wrongTicket = upload(2,1);
        String expired = upload(1,1);
        db.update("UPDATE file_attachment SET expires_at=? WHERE id=?", Timestamp.from(Instant.now().minusSeconds(1)), Long.parseLong(expired));
        String ordinary = data(mvc.perform(multipart("/api/files").file(png()).with(as(REPORTER,"REPORTER")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray()).get("id").asText();
        String chat = data(mvc.perform(multipart("/api/tickets/1/chat/uploads").file(png()).with(as(WORKER,"WORKER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get("id").asText();
        mvc.perform(multipart(TASK+"/repair/uploads?version=0").file(png()).with(as(WORKER,"WORKER")))
                .andExpect(status().isConflict());
        mvc.perform(multipart(TASK+"/repair/uploads?version=1").file(png()).with(as(OTHER,"WORKER")))
                .andExpect(status().isForbidden());
        for (String invalid : List.of(wrongTicket,ordinary,chat,expired,"999999")) {
            finish(Map.of("version",1,"repairNote","应回滚","photoIds",List.of(valid,invalid))).andExpect(status().isBadRequest());
            assertThat(count("ticket_log","action='REPAIR_COMPLETED'")).isZero();
            assertThat(count("dispatch_event","event_type='REPAIR_COMPLETED'")).isZero();
            assertThat(count("file_attachment","stage='REPAIR'")).isZero();
            assertThat(db.queryForObject("SELECT status FROM ticket WHERE id=1",String.class)).isEqualTo("ASSIGNED");
            assertThat(count("file_attachment","id="+valid+" AND stage='REPAIR_TEMP' AND state='TEMP'")).isOne();
        }
        finish(Map.of("version",1,"photoIds",List.of(valid,valid))).andExpect(status().isBadRequest());
        finish(Map.of("version",1,"repairNote","字".repeat(501))).andExpect(status().isBadRequest());
        finish(Map.of("version",1,"photoIds",List.of(valid,"1","2","3"))).andExpect(status().isBadRequest());
        finish(Map.of("version",1,"photoIds",List.of(valid))).andExpect(status().isOk());
    }

    /** 返工后旧临时图不能进入新轮，两个完成日志各自独立。 */
    @Test
    void reworkDoesNotMixOldAndNewCompletionEvidence() throws Exception {
        String old = upload(1,1);
        String stale = upload(1,1);
        finish(Map.of("version",1,"repairNote","首次修理","photoIds",List.of(old))).andExpect(status().isOk());
        mvc.perform(post("/api/tickets/1/rework").with(as(REPORTER,"REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("version",2,"reason","仍有故障")))).andExpect(status().isOk());
        mvc.perform(get("/api/files/"+stale).with(as(WORKER,"WORKER"))).andExpect(status().isForbidden());
        finish(Map.of("version",3,"repairNote","第二轮","photoIds",List.of(stale))).andExpect(status().isBadRequest());
        String fresh = upload(1,3);
        finish(Map.of("version",3,"repairNote","第二轮","photoIds",List.of(fresh))).andExpect(status().isOk());
        JsonNode timeline = data(mvc.perform(get(TASK+"/timeline").with(as(WORKER,"WORKER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        assertThat(timeline).hasSize(3);
        assertThat(timeline.get(0).get("repairEvidence").get("note").asText()).isEqualTo("首次修理");
        assertThat(timeline.get(0).get("repairEvidence").get("photographs").get(0).get("id").asText()).isEqualTo(old);
        assertThat(timeline.get(1).has("repairEvidence")).isFalse();
        assertThat(timeline.get(2).get("repairEvidence").get("note").asText()).isEqualTo("第二轮");
        assertThat(timeline.get(2).get("repairEvidence").get("photographs").get(0).get("id").asText()).isEqualTo(fresh);
        finish(Map.of("version",3,"repairNote","首次修理","photoIds",List.of(old))).andExpect(status().isConflict());
        assertThat(count("file_attachment","stage='REPAIR'")).isEqualTo(2);
    }

    /** 老无字段请求不强制填写，也不伪造完成照片/说明。 */
    @Test
    void omittedOptionalEvidenceKeepsLegacyCompletion() throws Exception {
        finish(Map.of("version",1,"repairNote","","photoIds",List.of())).andExpect(status().isOk());
        finish(Map.of("version",1,"repairNote","","photoIds",List.of())).andExpect(status().isOk());
        finish(Map.of("version",1)).andExpect(status().isOk());
        mvc.perform(get(TASK+"/timeline").with(as(WORKER,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].repairEvidence").doesNotExist());
        assertThat(count("file_attachment","stage='REPAIR'")).isZero();
    }

    /** 返工附件严格隔离用途和轮次，绑定失败时不得退单，成功后双方按真实日志读取。 */
    @Test
    void reworkPhotosFollowTheirOwnLog() throws Exception {
        String path = "/api/tickets/1/rework";
        String wrong = upload(1,1);
        finish(Map.of("version",1)).andExpect(status().isOk());
        mvc.perform(multipart(path+"/uploads?version=2").file(png()).with(as(OTHER,"REPORTER")))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(path+"/uploads?version=1").file(png()).with(as(REPORTER,"REPORTER")))
                .andExpect(status().isConflict());
        var ids = new java.util.ArrayList<String>();
        for (int i = 0; i < 3; i++) {
            var response = mvc.perform(multipart(path+"/uploads?version=2").file(png()).with(as(REPORTER,"REPORTER")))
                    .andExpect(status().isOk()).andReturn().getResponse();
            ids.add(data(response.getContentAsByteArray()).get("id").asText());
        }
        String first = ids.get(0);
        for (var invalid : List.of(List.of(first,first),List.of(first,wrong),List.of(first,wrong,first,wrong),
                List.of(first,"999999999"))) {
            mvc.perform(post(path).with(as(REPORTER,"REPORTER")).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(Map.of("version",2,"reason","仍漏水","photoIds",invalid))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(path).with(as(REPORTER,"REPORTER")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("version",2,"reason","仍漏水","photoIds",ids))))
                .andExpect(status().isOk());
        mvc.perform(get(TASK+"/timeline").with(as(WORKER,"WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[1].repairEvidence.photographs.length()").value(3));
        mvc.perform(get("/api/files/"+first).with(as(WORKER,"WORKER"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/"+first).with(as(REPORTER,"REPORTER"))).andExpect(status().isOk());
        mvc.perform(get("/api/files/"+first).with(as(OTHER,"WORKER"))).andExpect(status().isForbidden());
    }

    /** 当前版本上传成功后返回真实临时附件标识。 */
    private String upload(long id,int version) throws Exception {
        var result = mvc.perform(multipart("/api/worker/tasks/"+id+"/repair/uploads?version="+version).file(png())
                .with(as(WORKER,"WORKER"))).andExpect(status().isOk()).andReturn();
        return data(result.getResponse().getContentAsByteArray()).get("id").asText();
    }

    /** 合规1像素PNG。 */
    private MockMultipartFile png() {
        byte[] raw = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j0xkAAAAASUVORK5CYII=");
        return new MockMultipartFile("file","现场.png","image/png",raw);
    }

    /** 真实完成HTTP入口。 */
    private ResultActions finish(Map<String,?> command) throws Exception {
        return mvc.perform(post(TASK+"/complete").with(as(WORKER,"WORKER"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(command)));
    }

    /** 只在已知合成表核验事务状态。 */
    private int count(String table,String condition) {
        return db.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE "+condition,Integer.class);
    }

    /** 标准响应数据体。 */
    private JsonNode data(byte[] bytes) throws Exception {
        return json.readTree(bytes).get("data");
    }

    /** 主体角色配合隔离数据库真实授权。 */
    private RequestPostProcessor as(long id,String... roles) {
        return authentication(new UsernamePasswordAuthenticationToken(
                new CurrentUser(id,"test","test",List.of(roles),List.of(),false),"",
                java.util.Arrays.stream(roles).map(role -> new SimpleGrantedAuthority("ROLE_"+role)).toList()));
    }
}

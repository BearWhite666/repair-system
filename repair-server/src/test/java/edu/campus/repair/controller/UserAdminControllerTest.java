package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.LoginRequest;
import edu.campus.repair.service.UserAdminService;
import edu.campus.repair.service.UserImportService;
import edu.campus.repair.support.IsolatedTokenStoreConfig;
import edu.campus.repair.util.UserCsv;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Isolated H2 integration checks for users, identifier sign-in and durable CSV results. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:users;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "app.users.import-poll-ms=3600000"
})
@Import({IsolatedTokenStoreConfig.class, edu.campus.repair.support.FastFixturePasswords.class})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserAdminControllerTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserImportService importService;
    @Autowired private UserAdminService users;

    /** Reset only this class's in-memory fixtures. */
    @BeforeEach
    void init() {
        for (String table : List.of("user_import_job", "audit_log", "user_role", "user_profile", "user_account",
                "college_number_sequence", "user_building_option", "user_numbering_org", "role_permission", "`role`")) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("INSERT INTO `role`(id,code,name) VALUES(1,'ADMIN','Admin'),(2,'REPORTER','Reporter'),(3,'WORKER','Worker')");
        jdbc.update("""
                INSERT INTO user_numbering_org(org_code,college_id,college_name,department_name,person_type)
                VALUES ('0317','c1','College 1','Dept 1','STAFF'),('0842','c1','College 1','Dept 2','STAFF'),
                       ('0760','c2','College 2','Dept 3','STUDENT')
                """);
    }

    /** Typed catalogs change current affiliation without changing the issued account. */
    @Test
    void profileCatalogsPreserveIssuedNumberAndLegacyValues() throws Exception {
        String number = make("STUDENT", "REPORTER", "0760");
        var id = jdbc.queryForObject("SELECT user_id FROM user_profile WHERE employee_no=?", Long.class, number);
        String url = "/api/admin/users/" + id;
        jdbc.update("UPDATE user_profile SET building='Legacy building' WHERE user_id=?", id);
        jdbc.update("INSERT INTO user_numbering_org(org_code,college_id,college_name,department_name,person_type) VALUES ('0761','c2','College 2','New Dept','STUDENT')");
        jdbc.update("INSERT INTO user_building_option(building_code,campus_name,zone_name,building_name,active) VALUES ('b1','North','Residence','Building A',TRUE),('b2','South',NULL,'Building A',FALSE)");
        mvc.perform(as(get("/api/admin/users/building-options"), "ADMIN")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].buildingCode").value("b1"));
        mvc.perform(as(get("/api/admin/users/building-options"), "WORKER")).andExpect(status().isForbidden());
        var input = new java.util.HashMap<String, Object>();
        input.put("version", 0);
        input.put("username", "fixture");
        input.put("displayName", "Fixture");
        input.put("role", "REPORTER");
        input.put("currentOrgCode", "0317");
        mvc.perform(as(put(url), "ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)))
                .andExpect(status().isBadRequest());
        input.remove("currentOrgCode");
        input.put("buildingCode", "b2");
        mvc.perform(as(put(url), "ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)))
                .andExpect(status().isBadRequest());
        input.put("buildingCode", "campus-North");
        mvc.perform(as(put(url), "ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)))
                .andExpect(status().isBadRequest());
        input.remove("buildingCode");
        mvc.perform(as(put(url), "ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.building").value("Legacy building"));
        input.put("version", 1);
        input.put("currentOrgCode", "0761");
        input.put("buildingCode", "b1");
        mvc.perform(as(put(url), "ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.employeeNo").value(number))
                .andExpect(jsonPath("$.data.orgCode").value("0760"))
                .andExpect(jsonPath("$.data.currentOrgCode").value("0761"))
                .andExpect(jsonPath("$.data.buildingCode").value("b1"));
        mvc.perform(as(put(url), "ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)))
                .andExpect(status().isConflict());
        input.put("version", 2);
        input.remove("buildingCode");
        input.remove("currentOrgCode");
        input.put("clearBuilding", true);
        mvc.perform(as(put(url), "ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.building").doesNotExist())
                .andExpect(jsonPath("$.data.currentOrgCode").value("0761"));
    }

    /** Exercise authorization, opaque organization mapping, first-change and reset through actual requests. */
    @Test
    void createSignInResetAndDisable() throws Exception {
        mvc.perform(as(get("/api/admin/users"), "WORKER")).andExpect(status().isForbidden());
        String first = make("STAFF", "WORKER", "0317");
        mvc.perform(as(get("/api/admin/users").param("personType", "STAFF")
                        .param("department", "Dept 1").param("q", first), "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(as(get("/api/admin/users").param("department", "Dept 2").param("q", first), "ADMIN"))
                .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(as(get("/api/admin/users").param("personType", "OTHER"), "ADMIN"))
                .andExpect(status().isBadRequest());
        String second = make("STAFF", "WORKER", "0842");
        String third = make("STUDENT", "REPORTER", "0760");
        assertThat(first).isEqualTo("2026031700001");
        assertThat(second).isEqualTo("2026084200002");
        assertThat(third).isEqualTo("2026076000001");

        String firstToken = login(first, first);
        mvc.perform(get("/api/categories").header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40302));
        String password = "Fixture-Only2!";
        String changed = mvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + firstToken).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("oldPassword", first, "newPassword", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String changedToken = json.readTree(changed).path("data").path("token").asText();
        long userId = jdbc.queryForObject("SELECT user_id FROM user_profile WHERE employee_no=?", Long.class, first);
        int version = jdbc.queryForObject("SELECT version FROM user_account WHERE id=?", Integer.class, userId);
        mvc.perform(as(post("/api/admin/users/" + userId + "/reset-password"), "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + version + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.mustChangePassword").value(true))
                .andExpect(jsonPath("$.data.temporaryPassword").doesNotExist());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + changedToken))
                .andExpect(status().isUnauthorized());
        login(first, first);
        assertThat(users.eligibleWorkers()).contains(userId);
        int current = jdbc.queryForObject("SELECT version FROM user_account WHERE id=?", Integer.class, userId);
        mvc.perform(as(patch("/api/admin/users/" + userId + "/status"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + current + ",\"status\":\"DISABLED\"}"))
                .andExpect(status().isNoContent());
        assertThat(users.eligibleWorkers()).doesNotContain(userId);
        assertThat(jdbc.queryForList("SELECT action FROM audit_log ORDER BY id", String.class))
                .containsExactly("USER_CREATE", "USER_CREATE", "USER_CREATE", "LOGIN", "CHANGE_PASSWORD",
                        "USER_PASSWORD_RESET", "LOGIN", "USER_STATUS_CHANGE");
        assertThat(jdbc.queryForList("SELECT resource_id FROM audit_log WHERE resource_type='USER_ACCOUNT' "
                + "AND result='SUCCESS' ORDER BY id", Long.class)).containsExactly(userId, userId, userId);
        assertThat(jdbc.queryForList("SELECT actor_user_id FROM audit_log WHERE resource_type='USER_ACCOUNT' "
                + "AND result='SUCCESS' ORDER BY id", Long.class)).containsExactly(userId, userId, userId);
    }

    /** Committed rows, duplicate source handling, same-key retry and owner-scoped results. */
    @Test
    void csvReportsInvalidRowsWithoutUndoingValidRows() throws Exception {
        byte[] csv = (UserCsv.HEADER + "\nname,Person,STAFF,2026,0317,,,WORKER,roster-a\n"
                + "name,Duplicate,STAFF,2026,0842,,,WORKER,roster-a\n"
                + "name,Other,STUDENT,2026,0760,,,REPORTER,roster-b\n").getBytes(StandardCharsets.UTF_8);
        var file = new MockMultipartFile("file", "roster.csv", "text/csv", csv);
        String response = mvc.perform(as(multipart("/api/admin/users/import").file(file), "ADMIN")
                        .header("Idempotency-Key", "users-fixture-key"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.data.total").value(3))
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(response).path("data").path("id").asText();
        // 创建时间必须来自本人任务的持久记录，而不是当前页面时间。
        java.time.Instant createdAt = jdbc.queryForObject("SELECT created_at FROM user_import_job WHERE id=?",
                (rs, row) -> rs.getTimestamp(1).toInstant(), id);
        assertThat(java.time.Instant.parse(json.readTree(response).path("data").path("createdAt").asText()))
                .isEqualTo(createdAt);
        mvc.perform(as(multipart("/api/admin/users/import").file(file), "ADMIN")
                        .header("Idempotency-Key", "users-fixture-key"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.data.id").value(id));
        importService.tick();
        String url = "/api/admin/users/imports/" + id;
        String detail = mvc.perform(as(get(url), "ADMIN")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETE"))
                .andExpect(jsonPath("$.data.success").value(2)).andExpect(jsonPath("$.data.failed").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(java.time.Instant.parse(json.readTree(detail).path("data").path("createdAt").asText()))
                .isEqualTo(createdAt);
        String history = mvc.perform(as(get("/api/admin/users/imports"), "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").value(id))
                .andExpect(jsonPath("$.data.items[0].status").value("COMPLETE"))
                .andExpect(jsonPath("$.data.items[0].success").value(2))
                .andExpect(jsonPath("$.data.items[0].failed").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(java.time.Instant.parse(json.readTree(history).path("data").path("items").get(0)
                .path("createdAt").asText())).isEqualTo(createdAt);
        // 额外投影字段仍只允许本人获取，不向其他管理员暴露任务时间。
        CurrentUser other = new CurrentUser(901L, "other-admin", "Other", List.of("ADMIN"), List.of(), false);
        var otherAuth = authentication(new UsernamePasswordAuthenticationToken(other, null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        mvc.perform(get("/api/admin/users/imports").with(otherAuth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get(url).with(otherAuth)).andExpect(status().isNotFound());
        mvc.perform(as(get(url + "/errors"), "ADMIN")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].line").value(3))
                .andExpect(jsonPath("$.data.items[0].code").value("DUPLICATE_SOURCE_PERSON"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_account", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_import_job WHERE payload IS NULL", Long.class))
                .isEqualTo(1);
    }

    /** Validate structurally large files without blocking on password hashing. */
    @Test
    void csvParserAllowsMoreThanOneThousandRowsAndKeepsPhysicalLines() {
        var body = UserCsv.HEADER + "\r\n" + "name,\"multiline\r\nname\",STUDENT,2026,0317,,,REPORTER,\r\n"
                + "name,Same name,STUDENT,2026,0317,,,REPORTER,\n".repeat(1100);
        var rows = UserCsv.parse(body.getBytes(StandardCharsets.UTF_8));
        assertThat(rows).hasSize(1101);
        assertThat(rows.get(1).line()).isEqualTo(4);
        assertThat(rows.get(0).fields().get(1)).isEqualTo("multiline\nname");
    }

    /** Exercise an actual background run above the former row limit without production-cost hashes. */
    @Test
    void wholeFileWith2500RowsCompletesWithOneReport() {
        var csv = new StringBuilder(UserCsv.HEADER).append('\n');
        for (int i = 0; i < 2500; i++) {
            csv.append("Repeated name,Example,STUDENT,2026,")
                    .append(i % 10 == 0 ? "0000" : "0317")
                    .append(",,,REPORTER,fixture-").append(i).append('\n');
        }
        var actor = new edu.campus.repair.common.dto.UserAdminModels.Actor(900L, null, null, "fixture-2500");
        var job = importService.submit(csv.toString().getBytes(StandardCharsets.UTF_8), "whole-file-fixture", actor);
        for (int i = 0; i < 100 && importService.state(job.id(), actor.userId()).processed() < 2500; i++) {
            importService.tick();
        }
        var completed = importService.state(job.id(), actor.userId());
        assertThat(completed.status()).isEqualTo("COMPLETE");
        assertThat(completed.success()).isEqualTo(2250);
        assertThat(completed.failed()).isEqualTo(250);
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT employee_no) FROM user_profile", Long.class))
                .isEqualTo(2250);
    }

    /** Five digits never wrap and independent colleges continue issuing numbers. */
    @Test
    void sequenceExhaustionDoesNotSpillIntoAnotherCollege() throws Exception {
        jdbc.update("INSERT INTO college_number_sequence (college_id,last_serial) VALUES ('c1',99998)");
        assertThat(make("STAFF", "WORKER", "0317")).endsWith("99999");
        mvc.perform(as(post("/api/admin/users"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"same\",\"displayName\":\"Fixture\",\"personType\":\"STAFF\","
                                + "\"startYear\":2026,\"orgCode\":\"0842\",\"role\":\"WORKER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("COLLEGE_SEQUENCE_EXHAUSTED")));
        assertThat(make("STUDENT", "REPORTER", "0760")).endsWith("00001");
    }

    /** Create a fixture user over HTTP. */
    private String make(String type, String role, String org) throws Exception {
        String body = mvc.perform(as(post("/api/admin/users"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("username", "same-name",
                                "displayName", "Same name", "personType", type, "role", role,
                                "startYear", 2026, "orgCode", org))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data").path("employeeNo").asText();
    }

    /** Log in over the live HTTP contract using non-production fixtures. */
    private String login(String number, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new LoginRequest(number, password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data").path("token").asText();
    }

    /** Give the isolated request a test role without needing a production administrator. */
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String role) {
        CurrentUser admin = new CurrentUser(900L, "fixture-admin", "Fixture", List.of(role), List.of(), false);
        return request.with(authentication(new UsernamePasswordAuthenticationToken(admin, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)))));
    }
}

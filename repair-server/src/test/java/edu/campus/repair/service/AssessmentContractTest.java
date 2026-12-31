package edu.campus.repair.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.GlobalExceptionHandler;
import edu.campus.repair.controller.AssessmentController;
import edu.campus.repair.mapper.AssessmentMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 通过 MVC 入口、真实查询与隔离的 H2 固定工单验证；不加载生产配置或后台服务。 */
class AssessmentContractTest {
    private static final String RANGE = "?from=2026-12-01&to=2026-12-31";
    private static final String API = "/api/admin/assessment/";
    private static final String ASSIGN = "2026-12-04 09:00:00";
    private static final String DEADLINE = "2026-12-05 09:00:00";
    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate db;
    private MockMvc mvc;

    /** 每个用例只连接内存数据库，精简建表保留查询所依赖的真实字段名与类型。 */
    @BeforeEach
    void setup() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=ROLE;TIME ZONE=UTC", "sa", "");
        db = new JdbcTemplate(ds);
        db.execute("CREATE TABLE user_account(id BIGINT PRIMARY KEY,status VARCHAR)");
        db.execute("CREATE TABLE `role`(id INT PRIMARY KEY,code VARCHAR)");
        db.execute("CREATE TABLE user_role(user_id BIGINT,role_id INT)");
        db.execute("CREATE TABLE permission(id INT PRIMARY KEY,code VARCHAR)");
        db.execute("CREATE TABLE role_permission(role_id INT,permission_id INT)");
        db.execute("CREATE TABLE user_profile(user_id BIGINT PRIMARY KEY,display_name VARCHAR,employee_no VARCHAR)");
        db.execute("CREATE TABLE ticket(id BIGINT PRIMARY KEY,category_id BIGINT,building_code VARCHAR,sla_deadline TIMESTAMP)");
        db.execute("CREATE TABLE dispatch_record(ticket_id BIGINT,ticket_version INT,worker_id BIGINT,created_at TIMESTAMP)");
        db.execute("CREATE TABLE ticket_sla_escalation(ticket_id BIGINT,observed_owner_id BIGINT,detected_at TIMESTAMP,deadline TIMESTAMP)");
        db.execute("CREATE TABLE ticket_review(ticket_id BIGINT,repair_worker_id BIGINT,repair_log_id BIGINT,score INT,created_at TIMESTAMP)");
        db.execute("CREATE TABLE ticket_log(id BIGINT PRIMARY KEY,ticket_id BIGINT,actor_id BIGINT,actor_role VARCHAR,"
                + "action VARCHAR,from_status VARCHAR,to_status VARCHAR,created_at TIMESTAMP)");
        db.update("INSERT INTO user_account VALUES(1,'ACTIVE'),(2,'ACTIVE'),(3,'ACTIVE')");
        db.update("INSERT INTO `role` VALUES(1,'ADMIN'),(2,'WORKER')");
        db.update("INSERT INTO user_role VALUES(1,1),(2,2),(3,2)");
        db.update("INSERT INTO permission VALUES(1,'ASSESSMENT_VIEW')");
        db.update("INSERT INTO role_permission VALUES(1,1)");
        db.update("INSERT INTO user_profile VALUES (2,'=SUM(1,1)','002'),(3,'B','003')");
        var service = new AssessmentService(new AssessmentMapper(new NamedParameterJdbcTemplate(ds)));
        mvc = MockMvcBuilders.standaloneSetup(new AssessmentController(service))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(event -> { })).build();
        login(1, "ADMIN");
    }

    /** 结束身份和内存连接；不影响其他测试。 */
    @AfterEach
    void close() {
        SecurityContextHolder.clearContext();
        db.execute("SHUTDOWN");
    }

    /** 设置测试请求的已有身份，数据库二次授权检查仍使用真实表。 */
    private void login(long id, String role) {
        var principal = new CurrentUser(id, "fixture", "fixture", List.of(role), List.of("ASSESSMENT_VIEW"), false);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
    }

    /** 写合成真实归属与到期状态，不引用开发数据库。 */
    private void assigned(int ticket, String at, String due) {
        db.update("INSERT INTO ticket VALUES (?,11,'BLDG',?)", ticket, due);
        db.update("INSERT INTO dispatch_record VALUES (?,1,2,?)", ticket, at);
        db.update("INSERT INTO ticket_log VALUES (?,?,NULL,'SYSTEM','DISPATCHED','PENDING','ASSIGNED',?)", ticket * 10, ticket, at);
    }

    /** 写维修工真实完工事件；工单号与日志号可独立重复引用。 */
    private void complete(int log, int ticket, int worker, String at) {
        db.update("INSERT INTO ticket_log VALUES (?,?,?,'WORKER','REPAIR_COMPLETED','ASSIGNED','PENDING_CONFIRM',?)",
                log, ticket, worker, at);
    }

    /** 检查用户入口返回的 JSON 业务数据。 */
    private JsonNode data(String query) throws Exception {
        var response = mvc.perform(get(API + "performance" + query)).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("data");
    }

    /** 10 单中有 2 个超时，复算一致，真实星级与 CSV 转义正确。 */
    @Test
    void tenAssignedTwoLateAndRepeatable() throws Exception {
        for (int i = 1; i <= 10; i++) {
            assigned(i, ASSIGN, DEADLINE);
            complete(i * 10 + 1, i, 2, i <= 2 ? "2026-12-05 10:00:00" : "2026-12-04 10:00:00");
        }
        db.update("INSERT INTO ticket_review VALUES (1,2,11,4,'2026-12-08 08:00:00')");
        JsonNode a = data(RANGE + "&pageSize=1");
        var r = a.get("items").get(0);
        assertThat(a.get("total").asInt()).isEqualTo(2);
        assertThat(r.get("assignedCount").asInt()).isEqualTo(10);
        assertThat(r.get("completedCount").asInt()).isEqualTo(10);
        assertThat(r.get("slaSampleCount").asInt()).isEqualTo(10);
        assertThat(r.get("overdueRate").asDouble()).isEqualTo(20);
        assertThat(r.get("score").asDouble()).isEqualTo(86);
        assertThat(data(RANGE + "&pageSize=1")).isEqualTo(a);
        var out = mvc.perform(get(API + "export.csv" + RANGE + "&pageSize=1")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(out).contains("\"'=SUM(1,1)\"", "\"'002\"", "\"'003\"");
    }

    /** 按截止时责任归属而非扫描时责任；未到期和已转出均不当作准时。 */
    @Test
    void transferAfterDeadlineAndUnfinishedAreNotNewOwnerFault() throws Exception {
        assigned(1, ASSIGN, DEADLINE);
        db.update("INSERT INTO dispatch_record VALUES(1,2,3,'2026-12-05 12:00:00')");
        db.update("INSERT INTO ticket_sla_escalation VALUES(1,3,'2026-12-05 13:00:00',?)", DEADLINE);
        complete(12, 1, 3, "2026-12-06 01:00:00");
        assigned(2, ASSIGN, "2027-02-01 00:00:00");
        JsonNode rows = data(RANGE).get("items");
        assertThat(rows.get(0).get("assignedCount").asInt()).isEqualTo(2);
        assertThat(rows.get(0).get("slaSampleCount").asInt()).isEqualTo(1);
        assertThat(rows.get(0).get("overdueRate").asInt()).isEqualTo(100);
        assertThat(rows.get(1).get("slaSampleCount").asInt()).isZero();
        assertThat(rows.get(1).get("score").isNull()).isTrue();
        assertThat(rows.get(1).get("avgProcessingHours").asDouble()).isEqualTo(13);
    }

    /** 上海月界、返工去重、后补评价不污染原月，筛选维度逐项生效。 */
    @Test
    void monthBoundaryReworkAndScope() throws Exception {
        assigned(1, "2026-11-30 16:00:00", DEADLINE);
        complete(11, 1, 2, "2026-12-01 00:00:00");
        db.update("INSERT INTO ticket_log VALUES(12,1,5,'REPORTER','TICKET_REWORK_REQUESTED','PENDING_CONFIRM','PROCESSING','2026-12-01 01:00:00')");
        complete(13, 1, 2, "2026-12-01 03:00:00");
        db.update("INSERT INTO ticket_review VALUES(1,2,13,5,'2026-12-31 16:00:00')");
        assigned(2, "2026-12-31 16:00:00", "2027-01-03 05:00:00");
        JsonNode r = data(RANGE + "&workerId=2&categoryId=11&buildingCode=BLDG").get("items").get(0);
        assertThat(r.get("assignedCount").asInt()).isOne();
        assertThat(r.get("completedCount").asInt()).isOne();
        assertThat(r.get("reworkRate").asInt()).isEqualTo(100);
        assertThat(r.get("timedRounds").asInt()).isEqualTo(2);
        assertThat(r.get("avgProcessingHours").asDouble()).isEqualTo(5);
        assertThat(r.get("satisfaction").isNull()).isTrue();
        assertThat(data(RANGE + "&categoryId=12").get("items").get(0).get("assignedCount").asInt()).isZero();
        assertThat(data("?from=2027-01-01&to=2027-01-31&workerId=2").get("items").get(0).get("reviewCount").asInt()).isOne();
    }

    /** 截止前完工又在截止前被打回，未有新完工或超时证明，不能将旧完工充当准时。 */
    @Test
    void reworkBeforeDeadlineCannotSupplyTimelySample() throws Exception {
        assigned(1, ASSIGN, DEADLINE);
        complete(11, 1, 2, "2026-12-04 10:00:00");
        db.update("INSERT INTO ticket_log VALUES(12,1,5,'REPORTER','TICKET_REWORK_REQUESTED','PENDING_CONFIRM',"
                + "'PROCESSING','2026-12-04 11:00:00')");
        JsonNode r = data(RANGE).get("items").get(0);
        assertThat(r.get("assignedCount").asInt()).isOne();
        assertThat(r.get("slaSampleCount").asInt()).isZero();
        assertThat(r.get("overdueRate").isNull()).isTrue();
    }

    /** 匿名、纯维修工及授权已撤销的管理员在查询和下载入口都被拒绝。 */
    @Test
    void bothEndpointsRequireCurrentAdminGrant() throws Exception {
        for (String path : List.of("performance", "export.csv")) {
            SecurityContextHolder.clearContext();
            mvc.perform(get(API + path + RANGE)).andExpect(status().isUnauthorized());
            login(2, "WORKER");
            var denied = mvc.perform(get(API + path + RANGE)).andExpect(status().isForbidden()).andReturn();
            assertThat(json.readTree(denied.getResponse().getContentAsByteArray()).get("code").asInt()).isEqualTo(40301);
        }
        login(1, "ADMIN");
        db.update("DELETE FROM role_permission");
        mvc.perform(get(API + "performance" + RANGE)).andExpect(status().isForbidden());
        mvc.perform(get(API + "export.csv" + RANGE)).andExpect(status().isForbidden());
    }

    /** 非法范围、未知维度以及过大页不能导致无条件查询。 */
    @Test
    void invalidFiltersFailClosed() throws Exception {
        for (String q : List.of("?from=2025-01-01&to=2026-12-01", RANGE + "&unknown=1",
                RANGE + "&categoryId=x", RANGE + "&pageSize=101")) {
            mvc.perform(get(API + "performance" + q)).andExpect(status().isBadRequest());
        }
    }
}

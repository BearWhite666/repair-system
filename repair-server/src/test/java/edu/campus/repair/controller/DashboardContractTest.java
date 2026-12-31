package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 经真实 HTTP 控制器、路由权限和 SQL 读取独立 H2 合成数据；禁连正式服务。 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dashboard_contract;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
    "spring.datasource.username=sa", "spring.datasource.password=", "spring.flyway.enabled=false",
    "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=1", "spring.rabbitmq.host=127.0.0.1", "spring.rabbitmq.port=1",
    "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration,"
        + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
        + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
    "report.storage=target/dashboard-contract-test", "report.ai.url=", "app.dev-seed.enabled=false",
    "emergency.production.model-enabled=false", "emergency.production.external-data-authorized=false",
    "dispatch.scheduler.enabled=false", "emergency.production.scheduler-enabled=false",
    "ticket.acceptance.scheduler-enabled=false", "notification.delivery.mode=DIRECT"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DashboardContractTest {
    private static final String URL = "/api/admin/dashboard";
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate db;
    @MockBean private StringRedisTemplate redis;
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));

    /** 10 张范围内工单和两张贴边界的范围外工单，两次完工日志只计最终一次。 */
    @BeforeAll
    void seed() {
        db.update("INSERT INTO role(id,code,name) VALUES(701,'ADMIN','管理')");
        db.update("INSERT INTO permission(id,code,name) VALUES(701,'DASHBOARD_VIEW','查看')");
        db.update("INSERT INTO role_permission(role_id,permission_id) VALUES(701,701)");
        db.update("INSERT INTO user_account(id,username,password_hash) VALUES(701,'a','x'),(702,'w','x')");
        db.update("INSERT INTO user_role(user_id,role_id) VALUES(701,701)");
        db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(702,'维修员','7002')");
        db.update("INSERT INTO category(id,name) VALUES(701,'照明'),(702,' =SUM(1,2)')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','测试','甲'),('B','测试','乙')");
        LocalDateTime start = today.atStartOfDay(ZoneId.of("Asia/Shanghai")).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        List<String> states = List.of("PENDING","NEEDS_DISPATCH","ASSIGNED","PROCESSING","IN_PROGRESS","PENDING_CONFIRM","PENDING_CONFIRM",
                "COMPLETED","COMPLETED","CANCELLED","PENDING","PENDING");
        for (int i = 0; i < states.size(); i++) {
            LocalDateTime at = i == 10 ? start.minusNanos(1000000) : i == 11 ? start.plusDays(1) : start;
            db.update("""
                    INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,description,priority,status,source,
                    accepted,created_at,sla_deadline,assignee_id,completed_at,overdue) VALUES(?,?,?,?,?,?,'1','无','NORMAL',?,'NONE',TRUE,?,?,?,?,?)
                    """, 701+i, String.format("RP%015d",i), 701,
                    i == 7 ? 702 : 701, i == 7 ? "B" : "A", i == 7 ? "乙" : "甲", states.get(i), at, at.plusHours(24),
                    i == 7 ? 702 : null, i == 7 ? start.plusHours(4) : null, i == 2);
        }
        db.update("""
                INSERT INTO ticket_log(id,ticket_id,actor_id,action,actor_role,from_status,to_status,created_at)
                VALUES(701,708,702,'REPAIR_COMPLETED','WORKER','PROCESSING','PENDING_CONFIRM',?),
                      (702,708,702,'REPAIR_COMPLETED','WORKER','PROCESSING','PENDING_CONFIRM',?)
                """, start.plusHours(1), start.plusHours(3));
        db.update("""
                INSERT INTO ticket_log(id,ticket_id,actor_id,action,actor_role,from_status,to_status,created_at)
                VALUES(703,706,702,'REPAIR_COMPLETED','WORKER','PROCESSING','PENDING_CONFIRM',?)
                """, start.plusHours(20));
        db.update("INSERT INTO ticket_review(ticket_id,reporter_id,repair_worker_id,repair_log_id,score,created_at) VALUES(708,701,702,702,4,?)",
                start.plusHours(4));
    }

    /** 授权使用真实业务上下文，维修工即使声称持有 permission 仍被拒绝。 */
    private RequestPostProcessor identity(String role) {
        var user = new CurrentUser("ADMIN".equals(role) ? 701 : 702, role, role, List.of(role), List.of("DASHBOARD_VIEW"), false);
        return authentication(new UsernamePasswordAuthenticationToken(user, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /** 通过浏览器使用的接口核对时区、状态、真实评价、去重时长及筛选字典。 */
    @Test
    void tenTicketsMatchCohortAndNaturalDay() throws Exception {
        mvc.perform(get(URL).param("from", today.toString()).param("to", today.toString()).with(identity("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(10))
                .andExpect(jsonPath("$.data.pending").value(2)).andExpect(jsonPath("$.data.processing").value(3))
                .andExpect(jsonPath("$.data.confirming").value(2)).andExpect(jsonPath("$.data.completedToday").value(1))
                .andExpect(jsonPath("$.data.overdue").value(1)).andExpect(jsonPath("$.data.avgProcessingHours").value(3.0))
                .andExpect(jsonPath("$.data.satisfaction").value(4.0)).andExpect(jsonPath("$.data.trend[0].count").value(10))
                .andExpect(jsonPath("$.data.ratings[3].count").value(1));
        mvc.perform(get(URL+"/options").with(identity("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.workers[0].value").value("702"));
        mvc.perform(get(URL).param("workerId","987").with(identity("ADMIN"))).andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.satisfaction").isEmpty()).andExpect(jsonPath("$.data.avgProcessingHours").isEmpty());
    }

    /** 同一筛选只导出一张，CSV 不运行公式，XLSX 是无公式的工作簿。 */
    @Test
    void filteredDownloadsMatchAndAreInert() throws Exception {
        for (String format : List.of("csv","xlsx")) {
            byte[] bytes = mvc.perform(get(URL+"/export").with(identity("ADMIN")).param("from",today.toString())
                    .param("to",today.toString()).param("categoryId","702").param("buildingCode","B").param("workerId","702").param("format",format))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            if ("csv".equals(format)) {
                String csv = new String(bytes,StandardCharsets.UTF_8);
                assertThat(csv).startsWith("\uFEFF").contains("' =SUM(1,2)").contains("RP000000000000007");
                assertThat(csv.lines().count()).isEqualTo(2);
            } else {
                boolean sheet = false;
                try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                    for (var item=zip.getNextEntry(); item!=null; item=zip.getNextEntry()) {
                        if ("xl/worksheets/sheet1.xml".equals(item.getName())) {
                            var xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(zip.readAllBytes()));
                            assertThat(xml.getElementsByTagName("row").getLength()).isEqualTo(2);
                            assertThat(xml.getElementsByTagName("f").getLength()).isZero();
                            assertThat(xml.getDocumentElement().getTextContent()).contains("RP000000000000007"," =SUM(1,2)");
                            sheet = true;
                        }
                    }
                }
                assertThat(sheet).isTrue();
            }
        }
    }

    /** 并列验证维修工越权、撤权后的旧登录态与错误筛选拒绝而非回退全库。 */
    @Test
    @Transactional
    void forbiddenOrInvalidNeverBroadensResults() throws Exception {
        for (String path : List.of(URL,URL+"/options",URL+"/export")) {
            mvc.perform(get(path).with(identity("WORKER"))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        }
        mvc.perform(get(URL).with(identity("ADMIN")).param("bad","value")).andExpect(status().isBadRequest());
        mvc.perform(get(URL).with(identity("ADMIN")).param("from","2020-01-01")).andExpect(status().isBadRequest());
        db.update("DELETE FROM role_permission WHERE role_id=701");
        mvc.perform(get(URL+"/export").with(identity("ADMIN"))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
    }
}

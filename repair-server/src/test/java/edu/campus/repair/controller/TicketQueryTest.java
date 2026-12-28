package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 工单查询隔离测试。 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:progress;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.transaction.annotation.Transactional
class TicketQueryTest {
    @Autowired private JdbcTemplate db;
    @Autowired private MockMvc mvc;

    /** 两个报修人和两位维修工。 */
    @BeforeEach
    void seed() {
        db.update("INSERT INTO user_account(id,username,password_hash) VALUES(100,'a','x'),(101,'b','x'),(102,'c','x'),(103,'d','x')");
        db.update("INSERT INTO category(id,name) VALUES(10,'照明'),(11,'水电')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','图书馆')");
        for (int i = 1; i <= 3; i++) {
            db.update("INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,description,priority,status,"
                    + "source,accepted,created_at,sla_deadline,assignee_id) VALUES(?,?,?,?,'A','图书馆','301','灯','NORMAL','PENDING',"
                    + "'NONE',false,'2026-01-01','2026-01-02',102)", i, "T" + i, i == 3 ? 101 : 100, i == 3 ? 11 : 10);
        }
        db.update("INSERT INTO ticket_collaborator VALUES(1,103)");
        db.update("INSERT INTO ticket_log(ticket_id,actor_id,action,to_status,created_at,remark) "
                + "VALUES(1,100,'CREATE','PENDING',CURRENT_TIMESTAMP,'已提交')");
    }

    /** 构造身份。 */
    private RequestPostProcessor as(long id, String... roles) {
        var user = new CurrentUser(id, "test", "测试", List.of(roles), List.of(), false);
        return authentication(new UsernamePasswordAuthenticationToken(user, null, List.of(new SimpleGrantedAuthority("ROLE_" + roles[0]))));
    }

    /** 覆盖多角色范围、旧分类、排序和边界。 */
    @Test
    void list() throws Exception {
        db.update("UPDATE category SET status='DISABLED' WHERE id=10");
        var me = as(100, "REPORTER", "ADMIN");
        mvc.perform(get("/api/tickets?scope=mine&size=1&page=2&categoryId=10&status=PENDING").with(me))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(2))
                .andExpect(jsonPath("$.data.result.items[0].id").value("1")).andExpect(jsonPath("$.data.categories.length()").value(1));
        mvc.perform(get("/api/tickets?size=50").with(as(103, "WORKER"))).andExpect(jsonPath("$.data.result.total").value(1));
        for (String q : List.of("size=0", "size=51", "status=BAD", "from=bad", "from=2026-02-01T00:00:00Z&to=2026-01-01T00:00:00Z")) {
            mvc.perform(get("/api/tickets?" + q).with(me)).andExpect(jsonPath("$.code").value(40001));
        }
    }

    /** 验证日期边界及同一毫秒写入的事件次序。 */
    @Test
    void history() throws Exception {
        var me = as(100, "REPORTER");
        var time = db.queryForObject("SELECT created_at FROM ticket WHERE id=1", java.sql.Timestamp.class).toInstant();
        mvc.perform(get("/api/tickets").param("from", time.toString()).param("to", time.plusSeconds(1).toString()).with(me))
                .andExpect(jsonPath("$.data.result.total").value(2));
        mvc.perform(get("/api/tickets").param("to", time.toString()).with(me))
                .andExpect(jsonPath("$.data.result.total").value(0));
        db.update("UPDATE ticket_log SET created_at='2026-01-01'");
        db.update("INSERT INTO ticket_log(ticket_id,actor_id,action,to_status,created_at,remark) VALUES"
                + "(1,102,'ASSIGN','ASSIGNED','2026-01-02','上门'),(1,102,'FINISH','PENDING_CONFIRM','2026-01-02','完成')");
        mvc.perform(get("/api/tickets/1/timeline").with(me))
                .andExpect(jsonPath("$.data[0].action").value("CREATE"))
                .andExpect(jsonPath("$.data[1].action").value("ASSIGN"))
                .andExpect(jsonPath("$.data[2].remark").value("完成"));
    }

    /** 详情与时间线独立授权。 */
    @Test
    void detail() throws Exception {
        for (String suffix : List.of("", "/timeline")) {
            String path = "/api/tickets/1" + suffix;
            mvc.perform(get(path).with(as(101, "REPORTER"))).andExpect(jsonPath("$.code").value(40301));
            mvc.perform(get(path).with(as(102, "WORKER"))).andExpect(status().isOk());
            mvc.perform(get(path).with(as(103, "WORKER"))).andExpect(status().isOk());
            mvc.perform(get("/api/tickets/99" + suffix).with(as(100, "REPORTER"))).andExpect(jsonPath("$.code").value(40401));
        }
        mvc.perform(get("/api/tickets/1/timeline?scope=mine").with(as(100, "REPORTER")))
                .andExpect(jsonPath("$.data[0].remark").value("已提交"));
    }

    /** 历史范围先于分页，报修端与维修端各自只读有权限的数据。 */
    @Test
    void activeAndHistoryPartitionBeforePaging() throws Exception {
        db.update("UPDATE ticket SET status='COMPLETED' WHERE id=1");
        db.update("UPDATE ticket SET status='PENDING_CONFIRM' WHERE id=2");
        db.update("UPDATE ticket SET status='CANCELLED' WHERE id=3");
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,description,priority,status,
                  source,accepted,created_at,sla_deadline,assignee_id)
                VALUES(4,'T4',100,10,'A','测试','301','测试','NORMAL','REJECTED','NONE',false,'2026-01-01','2026-01-02',103)
                """);
        var reporter = as(100, "REPORTER", "ADMIN");
        mvc.perform(get("/api/tickets?scope=mine&bucket=history&page=1&size=1").with(reporter))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(2))
                .andExpect(jsonPath("$.data.result.items[0].id").value("4"))
                .andExpect(jsonPath("$.data.categories.length()").value(1));
        mvc.perform(get("/api/tickets?scope=mine&bucket=history&page=2&size=1").with(reporter))
                .andExpect(jsonPath("$.data.result.total").value(2)).andExpect(jsonPath("$.data.result.items[0].id").value("1"));
        mvc.perform(get("/api/tickets?scope=mine&bucket=active").with(reporter))
                .andExpect(jsonPath("$.data.result.total").value(1)).andExpect(jsonPath("$.data.result.items[0].id").value("2"));
        mvc.perform(get("/api/tickets?scope=mine&bucket=history&status=REJECTED").with(reporter))
                .andExpect(jsonPath("$.data.result.total").value(1));
        mvc.perform(get("/api/tickets?scope=mine&bucket=active&status=COMPLETED").with(reporter))
                .andExpect(jsonPath("$.data.result.total").value(0));
        mvc.perform(get("/api/tickets?scope=mine").with(reporter)).andExpect(jsonPath("$.data.result.total").value(3));
        mvc.perform(get("/api/tickets?scope=mine&bucket=other").with(reporter)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/tickets?bucket=history").with(reporter)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/tickets?scope=mine&bucket=history").with(as(101, "REPORTER")))
                .andExpect(jsonPath("$.data.result.total").value(1)).andExpect(jsonPath("$.data.result.items[0].id").value("3"));
        mvc.perform(get("/api/worker/tasks?bucket=history&size=1&page=2").with(as(102, "WORKER", "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.result.total").value(2))
                .andExpect(jsonPath("$.data.result.items[0].id").value("1"));
        mvc.perform(get("/api/worker/tasks?bucket=history").with(as(103, "WORKER")))
                .andExpect(jsonPath("$.data.result.total").value(2));
        mvc.perform(get("/api/worker/tasks?bucket=active").with(as(103, "WORKER")))
                .andExpect(jsonPath("$.data.result.total").value(0));
        mvc.perform(get("/api/worker/tasks?bucket=history").with(as(100, "ADMIN"))).andExpect(status().isForbidden());
    }

    /** 在独立的 H2 数据源中以十个客户端并发读取，不触碰开发库。 */
    @Test
    @org.junit.jupiter.api.Tag("special")
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void performance() throws Exception {
        org.junit.jupiter.api.Assertions.assertTrue(Boolean.getBoolean("progress.performance"),
                "须指定 -Dprogress.performance=true");
        var pool = java.util.concurrent.Executors.newFixedThreadPool(10);
        try {
            db.update("INSERT INTO ticket(ticket_no,reporter_id,category_id,building_code,building,room,description,priority,status,"
                    + "source,accepted,created_at,sla_deadline) SELECT CONCAT('PERF',X),100,10,'A','图书馆','301','灯','NORMAL','PENDING',"
                    + "'NONE',false,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP FROM SYSTEM_RANGE(1,9997) AS nums(X)");
            for (String path : List.of("/api/tickets", "/api/tickets/1", "/api/tickets/1/timeline")) {
                var tasks = new java.util.ArrayList<java.util.concurrent.Callable<Long>>();
                for (int i = 0; i < 100; i++) {
                    tasks.add(() -> {
                        long start = System.nanoTime();
                        mvc.perform(get(path + "?scope=mine").with(as(100, "REPORTER"))).andExpect(status().isOk());
                        return (System.nanoTime() - start) / 1000000;
                    });
                }
                var cold = pool.invokeAll(tasks.subList(0, 10));
                for (var sample : cold) {
                    System.out.println(path + " cold(ms)=" + sample.get());
                }
                var times = new java.util.ArrayList<Long>();
                for (var task : pool.invokeAll(tasks)) {
                    times.add(task.get());
                }
                times.sort(Long::compareTo);
                System.out.println(path + " P95(ms)=" + times.get(94));
                org.assertj.core.api.Assertions.assertThat(times.get(94)).isLessThanOrEqualTo(500L);
            }
        } finally {
            pool.shutdownNow();
            for (String table : List.of("ticket_collaborator", "ticket_log", "ticket", "category", "user_account", "user_building_option")) {
                db.update("DELETE FROM " + table);
            }
        }
    }
}

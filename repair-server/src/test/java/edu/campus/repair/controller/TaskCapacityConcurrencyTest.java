package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TaskRequestModels.Decision;
import edu.campus.repair.common.dto.TaskRequestModels.Submit;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.service.TaskRequestService;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;

/** 使用独立 H2、两个管理员事务与唯一剩余容量验证调度并发合同。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:task_concurrency;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
        "report.storage=target/task-concurrency-test", "report.ai.url=", "app.dev-seed.enabled=false",
        "dispatch.scheduler.enabled=false", "emergency.production.scheduler-enabled=false",
        "ticket.acceptance.scheduler-enabled=false", "notification.delivery.mode=DIRECT"
})
@ActiveProfiles("test")
class TaskCapacityConcurrencyTest {
    @Autowired private JdbcTemplate db;
    @Autowired private TaskRequestService service;
    @Autowired private TransactionTemplate tx;

    /** 同一个目标还剩一单，两条不同工单的同时审批只能生效一条。 */
    @Test
    void twoApprovalsCompeteForLastCapacity() throws Exception {
        tx.executeWithoutResult(ignored -> seed());
        long first = Long.parseLong(service.submit(user(201, "WORKER"), 1,
                new Submit(1, "TRANSFER", "203", "调度申请一")).id());
        long second = Long.parseLong(service.submit(user(202, "WORKER"), 2,
                new Submit(1, "TRANSFER", "203", "调度申请二")).id());
        var pool = Executors.newFixedThreadPool(2);
        try {
            var ready = new CountDownLatch(2);
            var go = new CountDownLatch(1);
            var a = pool.submit(() -> approve(101, first, ready, go));
            var b = pool.submit(() -> approve(102, second, ready, go));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("SUCCESS", "REJECTED");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket WHERE assignee_id=203", Integer.class)).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM task_request WHERE status='APPROVED'", Integer.class)).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM task_request WHERE status='PENDING_APPROVAL'", Integer.class)).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE event_type='TASK_REQUEST_APPROVED'",
                    Integer.class)).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
    }

    /** 两个实际事务分别执行审批，错误只能属于容量/冲突业务码。 */
    private String approve(long actor, long request, CountDownLatch ready, CountDownLatch go) throws InterruptedException {
        ready.countDown();
        if (!go.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("并发开始超时");
        }
        try {
            service.decide(user(actor, "ADMIN"), request, new Decision(1, true, null, null));
            return "SUCCESS";
        } catch (BizException ex) {
            // 实际库竞态应返回业务错误而不是 500，由数据库最终投影进一步断言。
            assertThat(ex.getMessage()).containsAnyOf("目标维修工", "工单或配置", "改派未生效");
            return "REJECTED";
        }
    }

    /** 真实角色与全部资格在独立测试库提交后，才可以启动两个连接。 */
    private void seed() {
        for (var entry : Map.of(101L, "ADMIN", 102L, "ADMIN", 201L, "WORKER", 202L, "WORKER",
                203L, "WORKER", 301L, "REPORTER").entrySet()) {
            long id = entry.getKey();
            String role = entry.getValue();
            db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(?,?,?,'ACTIVE')",
                    id, "task-concurrency-" + id, "unused");
            db.update("INSERT INTO user_profile(user_id,display_name,employee_no) VALUES(?,?,?)",
                    id, "合成" + id, Long.toString(20269121000000L + id));
            db.update("INSERT INTO role(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM role WHERE code=?)",
                    role, role, role);
            db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?", id, role);
        }
        db.update("INSERT INTO category(id,name) VALUES(10,'工单测试照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('A','东','教学楼')");
        db.update("INSERT INTO dispatch_worker_profile(worker_id,max_load,on_duty) VALUES(201,5,TRUE),(202,5,TRUE),(203,1,TRUE)");
        db.update("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES(201,10),(202,10),(203,10)");
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,description,
                  priority,status,source,accepted,created_at,sla_deadline,assignee_id,version)
                VALUES(1,'CT1',301,10,'A','教学楼','1','灯闪','灯','NORMAL','ASSIGNED','NONE',FALSE,
                    '2026-01-01','2099-01-02',201,1),
                      (2,'CT2',301,10,'A','教学楼','2','灯暗','灯','NORMAL','ASSIGNED','NONE',FALSE,
                    '2026-01-01','2099-01-02',202,1)
                """);
    }

    /** 仅使用已落库的合成身份。 */
    private static CurrentUser user(long id, String role) {
        return new CurrentUser(id, "test", "合成", List.of(role), List.of(), false);
    }
}

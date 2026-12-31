package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 合成账号与隔离 H2 下覆盖真实事务完成、竞争、流水、预警和权限。 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:inventory_contract;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
    "spring.datasource.username=sa", "spring.datasource.password=", "spring.flyway.enabled=false",
    "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=1", "spring.data.redis.database=0",
    "spring.rabbitmq.host=127.0.0.1", "spring.rabbitmq.port=1",
    "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration,"
        + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
        + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
    "report.storage=target/inventory-contract-test", "report.ai.url=", "app.dev-seed.enabled=false",
    "emergency.production.model-enabled=false", "emergency.production.external-data-authorized=false",
    "dispatch.scheduler.enabled=false", "emergency.production.scheduler-enabled=false",
    "ticket.acceptance.scheduler-enabled=false", "notification.delivery.mode=DIRECT"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class InventoryContractTest {
    private static final long ADMIN = 801L;
    private static final long REPORTER = 802L;
    private static final long WORKER = 803L;
    private static final String ITEMS = "/api/admin/inventory/items";
    private static final String MOVEMENTS = "/api/admin/inventory/movements";
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate db;
    @Autowired private ObjectMapper json;
    @Autowired private ApplicationContext context;
    @MockBean private StringRedisTemplate redis;

    /** 初始化隔离测试库的实际角色权限、分类和楼栋。 */
    @BeforeAll
    void fixture() {
        assertThat(context.getBeansOfType(RedisConnectionFactory.class)).isEmpty();
        assertThat(context.getBeansOfType(ConnectionFactory.class)).isEmpty();
        for (String role : List.of("ADMIN", "WORKER", "REPORTER")) {
            db.update("INSERT INTO role(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM role WHERE code=?)",
                    role, role, role);
        }
        for (var entry : Map.of("INVENTORY_MANAGE", "ADMIN", "INVENTORY_USE", "WORKER").entrySet()) {
            String code = entry.getKey();
            db.update("INSERT INTO permission(code,name) SELECT ?,? WHERE NOT EXISTS(SELECT 1 FROM permission WHERE code=?)",
                    code, code, code);
            db.update("""
                    INSERT INTO role_permission(role_id,permission_id)
                    SELECT r.id,p.id FROM role r JOIN permission p ON p.code=? WHERE r.code=?
                        AND NOT EXISTS(SELECT 1 FROM role_permission rp WHERE rp.role_id=r.id AND rp.permission_id=p.id)
                    """, code, entry.getValue());
        }
        account(ADMIN, "ADMIN");
        account(REPORTER, "REPORTER");
        account(WORKER, "WORKER");
        account(804L, "WORKER");
        account(805L, "REPORTER");
        db.update("INSERT INTO category(id,name) VALUES(801,'库存测试照明')");
        db.update("INSERT INTO user_building_option(building_code,campus_name,building_name) VALUES('IV','测试','测试楼')");
    }

    /** 验证重复登记、命令内容冲突、真实退料上限和阈值的严格边界。 */
    @Test
    void manualMovementAndLowStockAreAuditable() throws Exception {
        String item = item("LAMP", 8);
        var receipt = command("receipt01", item, "RECEIPT", 10);
        String first = id(postJson(MOVEMENTS, receipt, ADMIN, "ADMIN").andExpect(status().isOk()));
        assertThat(id(postJson(MOVEMENTS, receipt, ADMIN, "ADMIN").andExpect(status().isOk()))).isEqualTo(first);
        postJson(MOVEMENTS, command("receipt01", item, "RECEIPT", 9), ADMIN, "ADMIN").andExpect(status().isConflict());
        String out = id(postJson(MOVEMENTS, command("manual01", item, "MANUAL_OUT", 2), ADMIN, "ADMIN").andExpect(status().isOk()));
        lowCount("LAMP", 0);
        postJson(MOVEMENTS, command("manual02", item, "MANUAL_OUT", 1), ADMIN, "ADMIN").andExpect(status().isOk());
        lowCount("LAMP", 1);
        postJson(MOVEMENTS, Map.of("commandId","return01","itemId",item,"type","RETURN","quantity",1,
                "reason","实物退回","originalMovementId",out), ADMIN, "ADMIN").andExpect(status().isOk());
        lowCount("LAMP", 0);
        postJson(MOVEMENTS, Map.of("commandId","return02","itemId",item,"type","RETURN","quantity",2,
                "reason","实物退回","originalMovementId",out), ADMIN, "ADMIN").andExpect(status().isBadRequest());
        assertThat(balance(item)).isEqualTo(8);
        postJson(MOVEMENTS, receipt, WORKER, "WORKER")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        postJson(MOVEMENTS, command("decimal1", item, "RECEIPT", 1.5), ADMIN, "ADMIN").andExpect(status().isBadRequest());
    }

    /** 多项材料任一不足及晚到的照片绑定错误均不改变工单/库存；重放不会重扣。 */
    @Test
    void completedWorkUsesStockOnceAndFailureRollsBack() throws Exception {
        String first = item("FIRST", 9);
        String second = item("SECOND", 0);
        restock(first, "restock1", 10);
        restock(second, "restock2", 1);
        ticket(801, WORKER);
        mvc.perform(get("/api/worker/tasks/801/inventory-options").with(as(804L, "WORKER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/worker/tasks/801/inventory-options").with(as(WORKER, "WORKER"))).andExpect(status().isOk());
        var shortage = Map.of("version", 1, "materials", List.of(material(first, 2), material(second, 2)));
        finish(801, WORKER, shortage).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        var badPhoto = Map.of("version", 1, "photoIds", List.of("99999"), "materials", List.of(material(first, 2)));
        finish(801, WORKER, badPhoto).andExpect(status().isBadRequest());
        assertThat(balance(first)).isEqualTo(10);
        assertThat(balance(second)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT status FROM ticket WHERE id=801", String.class)).isEqualTo("ASSIGNED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket_log WHERE ticket_id=801", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dispatch_event WHERE ticket_id=801", Integer.class)).isZero();
        var exact = Map.of("version", 1, "materials", List.of(material(first, 2)));
        finish(801, WORKER, exact).andExpect(status().isOk());
        finish(801, WORKER, exact).andExpect(status().isOk());
        finish(801, WORKER, Map.of("version", 1)).andExpect(status().isOk());
        finish(801, WORKER, Map.of("version", 1, "materials", List.of())).andExpect(status().isConflict());
        assertThat(balance(first)).isEqualTo(8);
        assertThat(db.queryForObject("SELECT status FROM ticket WHERE id=801", String.class)).isEqualTo("PENDING_CONFIRM");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM inventory_movement WHERE ticket_id=801", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT positive_qty FROM inventory_movement WHERE ticket_id=801", Integer.class)).isEqualTo(2);
    }

    /** 用料是按完工日志保存的结果，返工不返库，第二轮可再领且只能由已授权角色查看。 */
    @Test
    void roundAndDetailAuthorizationStaySeparateFromStock() throws Exception {
        String item = item("ROUNDS", 0);
        restock(item, "round-in1", 10);
        ticket(802, WORKER);
        finish(802, WORKER, Map.of("version", 1, "materials", List.of(material(item, 2)))).andExpect(status().isOk());
        String route = "/api/tickets/802";
        postJson(route + "/rework", Map.of("version", 2, "reason", "需再次处理"), REPORTER, "REPORTER")
                .andExpect(status().isOk());
        assertThat(balance(item)).isEqualTo(8);
        finish(802, WORKER, Map.of("version", 3, "materials", List.of(material(item, 3)))).andExpect(status().isOk());
        assertThat(balance(item)).isEqualTo(5);
        assertThat(db.queryForList("""
                SELECT positive_qty FROM inventory_movement WHERE ticket_id=802 ORDER BY completion_log_id
                """, Integer.class)).containsExactly(2, 3);
        mvc.perform(get(route + "/timeline").with(as(REPORTER, "REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].materials[*].quantity").value(hasItems(2, 3)))
                .andExpect(jsonPath("$.data[*].materials[*].onHand").isEmpty());
        mvc.perform(get(route + "/timeline").with(as(805L, "REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/worker/tasks/802/timeline").with(as(WORKER, "WORKER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].materials[*].quantity").value(hasItems(2, 3)));
        mvc.perform(get("/api/tickets/management/802").with(as(ADMIN, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timeline[*].materials[*].quantity").value(hasItems(2, 3)));
    }

    /** 十张不同维修工的工单同时争五件备件，验证真实 SKU 行互斥而不是同账号串行。 */
    @Test
    void concurrentWorkNeverCreatesNegativeStock() throws Exception {
        String item = item("SHARED", 0);
        restock(item, "race-add", 5);
        var requests = new ArrayList<Future<Integer>>();
        var gate = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(10);
        try {
            for (long n = 0; n < 10; n++) {
                long worker = 810 + n;
                long ticket = 810 + n;
                account(worker, "WORKER");
                ticket(ticket, worker);
                requests.add(executor.submit(() -> {
                    if (!gate.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("并发测试未能开始");
                    }
                    return finish(ticket, worker, Map.of("version", 1, "materials", List.of(material(item, 1))))
                            .andReturn().getResponse().getStatus();
                }));
            }
            gate.countDown();
            var statuses = new ArrayList<Integer>();
            for (var request : requests) {
                statuses.add(request.get(30, TimeUnit.SECONDS));
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 200, 200, 200, 200, 400, 400, 400, 400, 400);
        } finally {
            executor.shutdownNow();
        }
        assertThat(balance(item)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM inventory_movement WHERE item_id=? AND reason_type='COMPLETION_USE'",
                Integer.class, item)).isEqualTo(5);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ticket WHERE id BETWEEN 810 AND 819 AND status='PENDING_CONFIRM'",
                Integer.class)).isEqualTo(5);
    }

    /** 创建一条库存档案。 */
    private String item(String sku, int threshold) throws Exception {
        var fields = Map.of("skuCode", sku, "name", "库存验收物品", "spec", "测试规格", "unit", "件", "lowThreshold", threshold);
        return id(postJson(ITEMS, fields, ADMIN, "ADMIN").andExpect(status().isOk()));
    }

    /** 新客户端省略编码；历史手工编码占用时不覆盖，流水只记录最终编码。 */
    @Test
    void generatedCodeAvoidsLegacyCollisionAndIsRecordedInMovements() throws Exception {
        long legacyId = Long.parseLong(item("LEGACY-COLLISION-PROBE", 0));
        String occupied = String.format(Locale.ROOT, "BJ-%06d", legacyId + 1);
        db.update("UPDATE inventory_item SET sku_code=? WHERE id=?", occupied, legacyId);

        JsonNode created = autoItem();
        String id = created.path("id").asText();
        String assigned = created.path("skuCode").asText();
        assertThat(Long.parseLong(id)).isEqualTo(legacyId + 1);
        assertThat(assigned).isEqualTo(occupied + "-1");
        assertThat(db.queryForObject("SELECT sku_code FROM inventory_item WHERE id=?", String.class, legacyId))
                .isEqualTo(occupied);
        restock(id, "sku-receipt-01", 2);
        assertThat(db.queryForObject("SELECT sku_snapshot FROM inventory_movement WHERE item_id=?", String.class, id))
                .isEqualTo(assigned);
    }

    /** 多请求并发创建时，生成的数字段对应不同数据库 ID，不留临时值。 */
    @Test
    void concurrentlyGeneratedCodesAreUnique() throws Exception {
        var executor = Executors.newFixedThreadPool(4);
        var gate = new CountDownLatch(1);
        var requests = new ArrayList<Future<JsonNode>>();
        try {
            for (int n = 0; n < 4; n++) {
                requests.add(executor.submit(() -> {
                    if (!gate.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Inventory creation did not start");
                    }
                    return autoItem();
                }));
            }
            gate.countDown();
            var codes = new ArrayList<String>();
            for (var request : requests) {
                JsonNode result = request.get(30, TimeUnit.SECONDS);
                long id = result.path("id").asLong();
                String code = result.path("skuCode").asText();
                assertThat(code).isEqualTo(String.format(Locale.ROOT, "BJ-%06d", id));
                codes.add(code);
            }
            assertThat(codes).doesNotHaveDuplicates();
        } finally {
            executor.shutdownNow();
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM inventory_item WHERE sku_code LIKE 'TMP-BJ-%'",
                Integer.class)).isZero();
    }

    private JsonNode autoItem() throws Exception {
        var fields = Map.of("name", "自动编码备件", "spec", "测试规格", "unit", "件");
        var result = postJson(ITEMS, fields, ADMIN, "ADMIN").andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).path("data");
    }

    /** 登记测试入库。 */
    private void restock(String item, String key, int number) throws Exception {
        postJson(MOVEMENTS, command(key, item, "RECEIPT", number), ADMIN, "ADMIN").andExpect(status().isOk());
    }

    /** 检查阈值过滤结果。 */
    private void lowCount(String sku, int rows) throws Exception {
        mvc.perform(get(ITEMS).param("q", sku).param("lowOnly", "true").with(as(ADMIN, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(rows));
    }

    /** 查询隔离库中真实余额。 */
    private int balance(String item) {
        return db.queryForObject("SELECT on_hand FROM inventory_item WHERE id=?", Integer.class, item);
    }

    /** 创建隔离测试账号及角色。 */
    private void account(long user, String role) {
        db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(?,?,'not-used','ACTIVE')",
                user, "inventory-test-" + user);
        db.update("INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?", user, role);
    }

    /** 创建当前分派给指定维修工的独立工单。 */
    private void ticket(long id, long worker) {
        Timestamp now = Timestamp.from(Instant.now());
        db.update("""
                INSERT INTO ticket(id,ticket_no,reporter_id,category_id,building_code,building,room,title,description,priority,
                    status,source,accepted,created_at,sla_deadline,assignee_id,version)
                VALUES(?,?,802,801,'IV','测试楼','301','库存测试','故障描述','NORMAL','ASSIGNED','NONE',TRUE,?,?,?,1)
                """, id, "RP20261228-" + String.format("%06d", id), now, now, worker);
    }

    /** 生成同一手工命令，也可用于测试非法浮点量。 */
    private static Map<String, Object> command(String key, String item, String type, Number qty) {
        return Map.of("commandId", key, "itemId", item, "type", type, "quantity", qty);
    }

    /** 生成一次完工请求中的领用明细。 */
    private static Map<String, Object> material(String item, int qty) {
        return Map.of("itemId", item, "quantity", qty);
    }

    /** 通过真实完工接口接入库存逻辑。 */
    private ResultActions finish(long id, long worker, Object body) throws Exception {
        return postJson("/api/worker/tasks/" + id + "/complete", body, worker, "WORKER");
    }

    /** 发送隔离测试 JSON 请求。 */
    private ResultActions postJson(String path, Object body, long actor, String role) throws Exception {
        return mvc.perform(post(path).with(as(actor, role)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body)));
    }

    /** 获取接口返回的流水或规格 ID。 */
    private String id(ResultActions actions) throws Exception {
        JsonNode data = json.readTree(actions.andReturn().getResponse().getContentAsByteArray()).path("data");
        return data.path("id").asText();
    }

    /** 建立带真实角色与库存权限的测试认证上下文。 */
    private static RequestPostProcessor as(long actor, String role) {
        return authentication(new UsernamePasswordAuthenticationToken(
                new CurrentUser(actor, "test", "test", List.of(role), List.of("INVENTORY_USE", "INVENTORY_MANAGE"), false),
                "", List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }
}

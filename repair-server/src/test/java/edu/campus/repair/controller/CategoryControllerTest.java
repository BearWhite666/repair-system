package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.AuditEvent;
import edu.campus.repair.service.DatabaseAuditService;
import edu.campus.repair.service.CategoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** H2 HTTP 与包间契约测试，覆盖全部分类接口及 ADMIN 无额外权限访问。 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:category;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CategoryControllerTest {
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private CategoryService service;
    @Autowired
    private PlatformTransactionManager transactions;
    @MockBean
    private DatabaseAuditService audit;

    /** 每轮只重置本类隔离库中的分类及模拟引用。 */
    @BeforeEach
    void seed() {
        reset(audit);
        jdbc.execute("CREATE TABLE IF NOT EXISTS test_ticket (id BIGINT PRIMARY KEY, category_id BIGINT UNSIGNED, FOREIGN KEY(category_id) REFERENCES category(id))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS test_faq (id BIGINT PRIMARY KEY, category_id BIGINT UNSIGNED, FOREIGN KEY(category_id) REFERENCES category(id))");
        jdbc.update("DELETE FROM test_ticket");
        jdbc.update("DELETE FROM test_faq");
        jdbc.update("DELETE FROM category");
        jdbc.update("INSERT INTO category(id,name,description,sort_order,status) VALUES(10,'照明','灯具',10,'ENABLED'),"
                + "(11,'水电',NULL,20,'ENABLED'),(12,'网络',NULL,30,'ENABLED'),(13,'家具',NULL,40,'ENABLED'),"
                + "(14,'旧设备',NULL,50,'DISABLED')");
    }

    /** @param builder 请求 @param role 角色 @return 带身份请求 */
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder builder, String role) {
        CurrentUser user = new CurrentUser(1, "test", "测试", List.of(role), List.of(), false);
        return builder.with(authentication(new UsernamePasswordAuthenticationToken(user, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)))));
    }

    /** 创建、编辑、排序、启停与空操作均可以由没有 CATEGORY_MANAGE 的 ADMIN 完成。 */
    @Test
    void adminHasAllCategoryAccess() throws Exception {
        String body = mvc.perform(as(post("/api/admin/categories"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"门禁\",\"icon\":\"wifi-high\",\"sortOrder\":-1}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.version").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = json.readTree(body).path("data").path("id").asText();
        mvc.perform(as(put("/api/admin/categories/" + id), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"新门禁\",\"description\":null,\"sortOrder\":-2,\"version\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.description").doesNotExist())
                .andExpect(jsonPath("$.data.icon").value("wifi-high"))
                .andExpect(jsonPath("$.data.version").value(1));
        mvc.perform(as(patch("/api/admin/categories/" + id + "/status"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DISABLED\",\"version\":1}")).andExpect(status().isNoContent());
        mvc.perform(as(patch("/api/admin/categories/" + id + "/status"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DISABLED\",\"version\":2}")).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT version FROM category WHERE id=?", Long.class, id)).isEqualTo(2L);
        assertThat(service.listEnabled()).noneMatch(row -> row.id().equals(id));
        assertThat(service.namesByIds(List.of(Long.parseLong(id)))).containsEntry(Long.parseLong(id), "新门禁");
        mvc.perform(as(patch("/api/admin/categories/" + id + "/status"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ENABLED\",\"version\":2}")).andExpect(status().isNoContent());
        mvc.perform(as(delete("/api/admin/categories/" + id).param("version", "3"), "ADMIN"))
                .andExpect(status().isNoContent());
        var details = org.mockito.ArgumentCaptor.forClass(AuditEvent.class);
        org.mockito.Mockito.verify(audit, org.mockito.Mockito.times(5))
                .appendInTransaction(details.capture());
        assertThat(details.getAllValues()).allSatisfy(detail -> {
            assertThat(detail.action()).startsWith("CATEGORY_");
            assertThat(detail.resourceId()).isEqualTo(Long.parseLong(id));
            assertThat(detail.operationId()).startsWith(id + ":");
            assertThat(detail.toString()).doesNotContain("门禁", "新门禁");
        });
    }

    /** 工单与 FAQ 的四种引用组合在两种分类状态下都受保护。 @param mask 引用位 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void deleteReferences(int mask) throws Exception {
        for (String state : List.of("ENABLED", "DISABLED")) {
            seed();
            jdbc.update("UPDATE category SET status=? WHERE id=10", state);
            if ((mask & 1) != 0) {
                jdbc.update("INSERT INTO test_ticket VALUES(900,10)");
            }
            if ((mask & 2) != 0) {
                jdbc.update("INSERT INTO test_faq VALUES(700,10)");
            }
            var result = mvc.perform(as(delete("/api/admin/categories/10").param("version", "0"), "ADMIN"));
            if (mask == 0) {
                result.andExpect(status().isNoContent());
            } else {
                result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
                assertThat(jdbc.queryForObject("SELECT version FROM category WHERE id=10", Long.class)).isZero();
            }
        }
    }

    /** 名称规范化、补充字符码点、非法类型与字段缺失。 */
    @Test
    void validationAndUnicode() throws Exception {
        for (String name : List.of("", " ", " 水电 ", "旧设备", "字".repeat(65))) {
            mvc.perform(as(post("/api/admin/categories"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("name", name)))).andExpect(status().isBadRequest());
        }
        mvc.perform(as(post("/api/admin/categories"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "𠀀".repeat(64))))).andExpect(status().isCreated());
        for (String input : List.of("{\"name\":\"门禁\",\"icon\":\"unknown\"}",
                "{\"name\":\"门禁\",\"sortOrder\":1.5}",
                "{\"name\":\"门禁\",\"sortOrder\":2147483648}", "{\"name\":\"门禁\",\"status\":\"PAUSED\"}",
                "{\"name\":\"门禁\",\"description\":\"" + "字".repeat(256) + "\"}")) {
            mvc.perform(as(post("/api/admin/categories"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                    .content(input)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        }
        mvc.perform(as(put("/api/admin/categories/10"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"灯\",\"sortOrder\":0,\"version\":0}")).andExpect(status().isBadRequest());
    }

    /** 分页输入、旧版本、不存在与删除重放。 */
    @Test
    void pagingAndConflicts() throws Exception {
        mvc.perform(as(get("/api/admin/categories").param("size", "1").param("page", "2"), "ADMIN"))
                .andExpect(jsonPath("$.data.items[0].name").value("水电")).andExpect(jsonPath("$.data.total").value(5));
        for (String size : List.of("0", "101", "abc")) {
            mvc.perform(as(get("/api/admin/categories").param("size", size), "ADMIN")).andExpect(status().isBadRequest());
        }
        mvc.perform(as(get("/api/admin/categories").param("page", "2147483647"), "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(as(delete("/api/admin/categories/10").param("version", "1"), "ADMIN")).andExpect(status().isConflict());
        mvc.perform(as(delete("/api/admin/categories/999").param("version", "0"), "ADMIN")).andExpect(status().isNotFound());
        mvc.perform(as(delete("/api/admin/categories/10"), "ADMIN")).andExpect(status().isBadRequest());
        mvc.perform(as(delete("/api/admin/categories/0").param("version", "0"), "ADMIN")).andExpect(status().isBadRequest());
    }

    /** 非管理员不能进入任何管理端点。 @param role 角色 */
    @ParameterizedTest
    @ValueSource(strings = {"REPORTER", "WORKER"})
    void rolesCannotManage(String role) throws Exception {
        for (var request : List.of(get("/api/admin/categories"), post("/api/admin/categories"),
                put("/api/admin/categories/10"), patch("/api/admin/categories/10/status"),
                delete("/api/admin/categories/10"))) {
            mvc.perform(as(request, role)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        }
        mvc.perform(as(get("/api/categories"), role)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4));
        mvc.perform(get("/api/categories")).andExpect(status().isUnauthorized());
    }

    /** 审计异常导致事务回滚，响应体与头部共享追踪编号。 */
    @Test
    void auditFailureRollsBackAndTraceMatches() throws Exception {
        doThrow(new IllegalStateException("audit unavailable")).when(audit).appendInTransaction(any());
        var response = mvc.perform(as(patch("/api/admin/categories/10/status"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\",\"version\":0}"))
                .andExpect(status().isInternalServerError()).andReturn().getResponse();
        assertThat(jdbc.queryForObject("SELECT status FROM category WHERE id=10", String.class)).isEqualTo("ENABLED");
        assertThat(jdbc.queryForObject("SELECT version FROM category WHERE id=10", Long.class)).isZero();
        assertThat(json.readTree(response.getContentAsString()).path("traceId").asText())
                .isEqualTo(response.getHeader("X-Request-Id"));
    }

    /** 下游锁校验须在事务内运行，停用项不能用于新绑定。 */
    @Test
    void enabledGuardRequiresTransaction() {
        assertThatThrownBy(() -> service.requireEnabled(10)).isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        TransactionTemplate tx = new TransactionTemplate(transactions);
        assertThat(tx.<String>execute(status -> service.requireEnabled(10).getName())).isEqualTo("照明");
        assertThatThrownBy(() -> tx.execute(status -> service.requireEnabled(14)))
                .hasMessageContaining("分类已停用");
    }

    /** 名称与状态先筛选再分页，计数采用相同条件。 */
    @Test
    void filterDirectory() throws Exception {
        mvc.perform(as(get("/api/admin/categories").param("q", " 电 ").param("status", "ENABLED")
                .param("size", "1"), "ADMIN")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].name").value("水电")).andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(as(get("/api/admin/categories").param("status", "OTHER"), "ADMIN"))
                .andExpect(status().isBadRequest());
    }
}

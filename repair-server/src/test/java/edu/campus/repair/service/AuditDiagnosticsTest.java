package edu.campus.repair.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AuditEvent;
import edu.campus.repair.common.dto.AuditFailure;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.DiagnosticsModels.ServerError;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.mapper.AuditLogMapper;
import edu.campus.repair.mapper.DiagnosticErrorMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 只连接独立临时 H2，验证关键审计真实性及诊断最小边界。 */
class AuditDiagnosticsTest {
    private static final CurrentUser ADMIN = new CurrentUser(9, "test", "test", List.of("ADMIN"), List.of("AUDIT_VIEW"), false);
    private static final String TRACE = "1234567890abcdef1234567890abcdef";
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private CriticalAuditWriter writer;
    private SecurityAuditReporter reporter;
    private AuditQueryService query;
    private DiagnosticsService diagnostic;

    /** 每项验证获得隔离数据库及受信权限上下文。 */
    @BeforeEach
    void start() {
        context = new AnnotationConfigApplicationContext(Local.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        jdbc.update("INSERT INTO user_account(id,username,password_hash,status) VALUES(9,'audit-admin','unused','ACTIVE')");
        jdbc.update("INSERT INTO `role`(id,code,name) VALUES(9,'ADMIN','审计测试角色')");
        jdbc.update("INSERT INTO permission(id,code,name) VALUES(9,'AUDIT_VIEW','审计查看')");
        jdbc.update("INSERT INTO user_role(user_id,role_id) VALUES(9,9)");
        jdbc.update("INSERT INTO role_permission(role_id,permission_id) VALUES(9,9)");
        tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        writer = context.getBean(CriticalAuditWriter.class);
        reporter = context.getBean(SecurityAuditReporter.class);
        query = context.getBean(AuditQueryService.class);
        diagnostic = context.getBean(DiagnosticsService.class);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(ADMIN, null, List.of()));
        MDC.put("traceId", TRACE);
    }

    /** 清理合成数据所在内存数据库与当前线程身份。 */
    @AfterEach
    void close() {
        SecurityContextHolder.clearContext();
        MDC.remove("traceId");
        context.close();
    }

    /** 无业务事务失败，同一操作只写一次，冲突不改原行。 */
    @Test
    void criticalTransactionAndReplay() {
        AuditEvent event = publish(2L);
        assertThatThrownBy(() -> writer.appendInTransaction(event)).isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        tx.executeWithoutResult(s -> writer.appendInTransaction(event));
        tx.executeWithoutResult(s -> writer.appendInTransaction(event));
        assertThat(count()).isEqualTo(1);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> writer.appendInTransaction(publish(3L)))).isInstanceOf(BizException.class);
        assertThat(count()).isEqualTo(1);
        assertThat(query.byTrace(ADMIN, TRACE)).singleElement().satisfies(row -> {
            assertThat(row.actorId()).isEqualTo("9");
            assertThat(row.action()).isEqualTo("KB_PUBLISH");
        });
    }

    /** 业务回滚时审计也撤销，随后独立失败摘要不会含自由文本。 */
    @Test
    void rollbackThenFailure() {
        tx.executeWithoutResult(s -> {
            writer.appendInTransaction(publish(2L));
            s.setRollbackOnly();
        });
        assertThat(count()).isZero();
        reporter.recordFailure(new AuditFailure("KB_PUBLISH", "KB_FAQ", 8L, "attempt-1", "FAILURE", "KB_WRITE_FAILED"));
        assertThat(count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT reason_code FROM audit_log", String.class)).isEqualTo("KB_WRITE_FAILED");
        assertThat(jdbc.queryForObject("SELECT before_data FROM audit_log", String.class)).isNull();
    }

    /** 故意制造独立H2审计写失败，真实合成业务SQL必须随事务回滚。 */
    @Test
    void storageFailureRollsBackBusinessRow() {
        jdbc.execute("CREATE TABLE audit_fixture(id BIGINT PRIMARY KEY)");
        jdbc.execute("ALTER TABLE audit_log ADD CONSTRAINT reject_fixture CHECK (action <> 'KB_PUBLISH')");
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.update("INSERT INTO audit_fixture(id) VALUES(77)");
            writer.appendInTransaction(publish(2L));
        })).isInstanceOf(BizException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_fixture", Integer.class)).isZero();
        assertThat(count()).isZero();
    }

    /** 拒绝访问与导出失败只记录允许的原因及固定资源。 */
    @Test
    void deniedAndFailedExport() {
        var worker = new CurrentUser(1, "test", "test", List.of("WORKER"), List.of("AUDIT_VIEW"), false);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(worker, null, List.of()));
        assertThatThrownBy(() -> query.list(worker, Map.of())).isInstanceOf(BizException.class);
        assertThat(jdbc.queryForObject("SELECT reason_code FROM audit_log WHERE action='AUDIT_ACCESS'", String.class)).isEqualTo("ACCESS_DENIED");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(ADMIN, null, List.of()));
        query.recordExportFailure(edu.campus.repair.common.response.BizCode.VALIDATION);
        assertThat(jdbc.queryForObject("SELECT reason_code FROM audit_log WHERE action='AUDIT_EXPORT'", String.class)).isEqualTo("INVALID_FILTER");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE before_data IS NOT NULL OR after_data IS NOT NULL", Integer.class))
                .isZero();
        assertThat(diagnostic.status(ADMIN).auditStatus()).isEqualTo("AVAILABLE");
    }

    /** 实际撤权后，旧会话的缓存角色与权限不允许列出、导出或诊断数据。 */
    @Test
    void revokedGrantRejectsStaleAdminContext() {
        var exportFilter = Map.of("from", "2026-12-27T00:00:00Z", "to", "2026-12-29T12:00:00Z");
        assertThat(query.list(ADMIN, Map.of()).rows()).isEmpty();
        assertThat(jdbc.update("DELETE FROM role_permission WHERE role_id=9 AND permission_id=9")).isOne();
        assertThatThrownBy(() -> query.list(ADMIN, Map.of())).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> query.export(ADMIN, exportFilter)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> diagnostic.lookup(ADMIN, null, TRACE)).isInstanceOf(BizException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE result='SUCCESS'", Integer.class)).isZero();
    }

    /** 匿名不能伪造成功；任何未登记字段阻止业务提交。 */
    @Test
    void invalidProjectionAndActor() {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> writer.appendInTransaction(
                new AuditEvent("KB_PUBLISH", "KB_FAQ", 8L, "publish", Map.of("rawText", "private"), Map.of()))))
                .isInstanceOf(IllegalArgumentException.class);
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> writer.appendInTransaction(publish(2L))))
                .isInstanceOf(BizException.class);
        assertThat(count()).isZero();
    }

    /** 旧快照拒绝回显、导出保留授权和精确追踪关联。 */
    @Test
    void historyAndExport() {
        jdbc.update("INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,before_data,trace_id,created_at)"
                + " VALUES(9,'USER_UPDATE','USER',7,'SUCCESS','SECRET',?,?)", TRACE,
                java.sql.Timestamp.from(Instant.parse("2026-12-28T10:00:00Z")));
        String id = query.list(ADMIN, Map.of()).rows().get(0).id();
        assertThat(query.detail(ADMIN, id).before()).isNull();
        byte[] csv = query.export(ADMIN, Map.of("from", "2026-12-27T00:00:00Z", "to", "2026-12-29T12:00:00Z"));
        assertThat(new String(csv, java.nio.charset.StandardCharsets.UTF_8)).contains("USER_UPDATE").doesNotContain("SECRET");
        assertThat(count()).isEqualTo(2);
        var worker = new CurrentUser(1, "test", "test", List.of("WORKER"), List.of("AUDIT_VIEW"), false);
        assertThatThrownBy(() -> query.list(worker, Map.of())).isInstanceOf(BizException.class);
    }

    /** 授权者仅可读取/筛选可信人员的当前显示名，历史快照、匿名身份和 CSV 不被补写。 */
    @Test
    void actorDisplayNameIsScopedToAuthorizedAuditRows() {
        jdbc.update("INSERT INTO user_profile(user_id,display_name,employee_no,phone) VALUES(9,?,?,?)",
                "测试管理员", "SENSITIVE_LOGIN_NUMBER", "18812345678");
        var occurred = java.sql.Timestamp.from(Instant.parse("2026-12-28T10:00:00Z"));
        String insert = "INSERT INTO audit_log(actor_user_id,actor_kind,action,resource_type,resource_id,"
                + "result,trace_id,created_at) VALUES(?,?,'AUDIT_ACCESS','AUDIT_LOG',NULL,'DENIED',?,?)";
        jdbc.update(insert, 9, null, TRACE, occurred);
        jdbc.update(insert, 9, "ANONYMOUS", TRACE, occurred);
        jdbc.update(insert, 9, "SYSTEM", TRACE, occurred);
        jdbc.update(insert, 999, "USER", TRACE, occurred);
        jdbc.update(insert, 0, null, TRACE, occurred);

        var named = query.list(ADMIN, Map.of("actorName", "测试管理员"));
        assertThat(named.total()).isOne();
        var known = named.rows().get(0);
        var numbered = query.list(ADMIN, Map.of("actorId", "9"));
        assertThat(numbered.total()).isOne();
        assertThat(numbered.rows()).extracting(row -> row.id()).containsExactly(known.id());
        assertThat(known.actorId()).isEqualTo("9");
        assertThat(known.actorDisplayName()).isEqualTo("测试管理员");
        var detail = query.detail(ADMIN, known.id());
        assertThat(detail.actorDisplayName()).isEqualTo("测试管理员");
        assertThat(detail.roleSnapshot()).isEmpty();
        assertThat(query.list(ADMIN, Map.of("actorName", "测试")).rows()).isEmpty();
        assertThat(query.list(ADMIN, Map.of("actorName", "测试管理员' OR 'a'='a")).rows()).isEmpty();
        assertThat(query.byTrace(ADMIN, TRACE)).hasSize(5).filteredOn(row -> !row.id().equals(known.id()))
                .allSatisfy(row -> assertThat(row.actorDisplayName()).isNull());
        assertThat(query.byTrace(ADMIN, TRACE)).filteredOn(row -> "ANONYMOUS".equals(row.actorKind()))
                .singleElement().satisfies(row -> assertThat(row.actorId()).isNull());
        assertThat(query.byTrace(ADMIN, TRACE)).filteredOn(row -> "999".equals(row.actorId()))
                .singleElement().satisfies(row -> assertThat(row.actorDisplayName()).isNull());
        var csv = query.export(ADMIN,
                Map.of("from", "2026-12-27T00:00:00Z", "to", "2026-12-29T12:00:00Z", "actorName", "测试管理员"));
        assertThat(new String(csv, java.nio.charset.StandardCharsets.UTF_8)).contains("AUDIT_ACCESS")
                .doesNotContain("测试管理员", "SENSITIVE_LOGIN_NUMBER", "18812345678", "ANONYMOUS");
        jdbc.update("UPDATE user_profile SET display_name='修改后的姓名' WHERE user_id=9");
        assertThat(query.detail(ADMIN, known.id()).actorDisplayName()).isEqualTo("修改后的姓名");
        jdbc.update("DELETE FROM role_permission WHERE role_id=9 AND permission_id=9");
        assertThatThrownBy(() -> query.list(ADMIN, Map.of("actorName", "修改后的姓名"))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> query.detail(ADMIN, known.id())).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> diagnostic.lookup(ADMIN, null, TRACE)).isInstanceOf(BizException.class);
    }

    /** 仅持久化枚举、真实上报凭证、精确查找并限量。 */
    @Test
    void diagnosticsAndRateLimit() {
        var receipt = diagnostic.accept(null, "VUE_ERROR", "USER", null);
        assertThat(receipt.code()).matches("D-[A-F0-9]{16}");
        context.publishEvent(new ServerError(TRACE));
        var lookup = diagnostic.lookup(ADMIN, receipt.code(), null);
        assertThat(lookup.traceId()).isEqualTo(TRACE);
        assertThat(lookup.clientErrors()).hasSize(1);
        assertThat(lookup.serverErrors()).hasSize(1);
        assertThat(lookup.logStatus()).isEqualTo("NOT_CONFIGURED");
        for (int i = 0; i < 19; i++) {
            diagnostic.accept(null, "WINDOW_ERROR", "UNKNOWN", null);
        }
        assertThatThrownBy(() -> diagnostic.accept(null, "VUE_ERROR", "USER", null)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> diagnostic.lookup(ADMIN, "D-0000000000000000", null)).isInstanceOf(BizException.class);
    }

    /** 合成知识发布变更。 */
    private AuditEvent publish(long version) {
        return new AuditEvent("KB_PUBLISH", "KB_FAQ", 8L, "publish:2", Map.of("status", "DRAFT"),
                Map.of("revision", version, "status", "PUBLISHED"));
    }

    /** 统计实际数据库中的审计行。 */
    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit_log", Integer.class);
    }

    /** 不加载应用的连接器、消息队列、外部模型或调度器。 */
    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    @Import({AuditLogMapper.class, DiagnosticErrorMapper.class, DatabaseAuditService.class, DatabaseSecurityAuditReporter.class,
            AuditQueryService.class, DiagnosticsService.class})
    static class Local {
        /** 启动只在内存中的真实 JDBC 事务数据库。 */
        @Bean(destroyMethod = "shutdown")
        DataSource dataSource() {
            return new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2)
                    .setName("audit-" + java.util.UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE")
                    .addScript(new ClassPathResource("schema-test.sql").getPath()).build();
        }

        /** 同事务数据库访问。 */
        @Bean
        JdbcClient jdbc(DataSource source) {
            return JdbcClient.create(source);
        }

        /** 真实本地事务管理器。 */
        @Bean
        PlatformTransactionManager transactionManager(DataSource source) {
            return new JdbcTransactionManager(source);
        }

        /** 仅用于固定元数据序列化。 */
        @Bean
        ObjectMapper mapper() {
            return new ObjectMapper();
        }

        /** 固定验证时间。 */
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);
        }
    }
}

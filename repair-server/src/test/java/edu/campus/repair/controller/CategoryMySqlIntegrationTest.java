package edu.campus.repair.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import edu.campus.repair.common.dto.CategoryCreateRequest;
import edu.campus.repair.common.dto.CategoryUpdateRequest;
import edu.campus.repair.service.CategoryService;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import static org.assertj.core.api.Assertions.assertThat;

/** 在一次性 MySQL 库重跑全部分类契约，并验证实际并发锁及唯一约束。 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "IT_DB_URL", matches = ".+")
class CategoryMySqlIntegrationTest extends CategoryControllerTest {
    @Autowired
    private org.springframework.context.ApplicationContext context;
    @Autowired
    private CategoryService categories;
    @Autowired
    private JdbcTemplate database;

    /** @param registry 一次性 MySQL 数据源与 Flyway 配置 */
    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("IT_DB_URL"));
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("IT_DB_USERNAME", "root"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("IT_DB_PASSWORD", "1234"));
        registry.add("spring.sql.init.mode", () -> "never");
        registry.add("spring.flyway.enabled", () -> true);
    }

    /** 同名并发创建仅成功一次，同版本编辑与停用也仅成功一次。 */
    @Test
    void concurrentWrites() throws Exception {
        race(() -> categories.create(new CategoryCreateRequest("门禁", null, null, 0, null), 1));
        assertThat(database.queryForObject("SELECT COUNT(*) FROM category WHERE name='门禁'", Long.class)).isEqualTo(1L);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> attempt(start,
                    () -> categories.update(10, new CategoryUpdateRequest("照明", null, null, 5, 0L), 1)));
            var b = pool.submit(() -> attempt(start, () -> {
                categories.changeStatus(10, "DISABLED", 0L, 1);
                return null;
            }));
            start.countDown();
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder("ok", "CATEGORY_VERSION_CONFLICT");
            assertThat(database.queryForObject("SELECT version FROM category WHERE id=10", Long.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /** 引用先提交、删除先提交、停用先提交的交错均无孤儿引用。 */
    @Test
    void referenceRaces() throws Exception {
        orderedRace(() -> {
            categories.requireEnabled(10);
            database.update("INSERT INTO test_ticket VALUES(901,10)");
        }, () -> {
            categories.delete(10, 0L, 1);
            return null;
        }, "CATEGORY_REFERENCED");
        database.update("DELETE FROM test_ticket");
        orderedRace(() -> categories.delete(10, 0L, 1), () -> {
            categories.requireEnabled(10);
            database.update("INSERT INTO test_ticket VALUES(901,10)");
            return null;
        }, "CATEGORY_NOT_FOUND");
        database.update("INSERT INTO category(id,name,status,sort_order) VALUES(10,'照明','ENABLED',10)");
        orderedRace(() -> categories.changeStatus(10, "DISABLED", 0L, 1), () -> {
            categories.requireEnabled(10);
            database.update("INSERT INTO test_ticket VALUES(901,10)");
            return null;
        }, "CATEGORY_DISABLED");
        assertThat(database.queryForObject("SELECT COUNT(*) FROM test_ticket", Long.class)).isZero();
    }

    /** @param first 首事务动作 @param second 竞争写 @param reason 第二事务预期错误 */
    private void orderedRace(Runnable first, Callable<?> second, String reason) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var locked = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        var tx = new org.springframework.transaction.support.TransactionTemplate(
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        try {
            var a = pool.submit(() -> tx.execute(status -> {
                first.run();
                locked.countDown();
                try {
                    if (!finish.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                        throw new IllegalStateException("race timed out");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                return null;
            }));
            assertThat(locked.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var b = pool.submit(() -> {
                try {
                    return tx.execute(status -> {
                        try {
                            second.call();
                            return "ok";
                        } catch (RuntimeException ex) {
                            throw ex;
                        } catch (Exception ex) {
                            throw new IllegalStateException(ex);
                        }
                    });
                } catch (edu.campus.repair.common.error.BizException ex) {
                    return ex.reason();
                }
            });
            finish.countDown();
            a.get(15, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(b.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(reason);
        } finally {
            finish.countDown();
            pool.shutdownNow();
        }
    }

    /** @param call 同时执行的创建 @throws Exception 线程错误 */
    private void race(Callable<?> call) throws Exception {
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> attempt(start, call));
            var b = pool.submit(() -> attempt(start, call));
            start.countDown();
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder("ok", "CATEGORY_NAME_DUPLICATE");
        } finally {
            pool.shutdownNow();
        }
    }

    /** @param start 同步点 @param call 写操作 @return 成功或业务原因 @throws Exception 线程异常 */
    private String attempt(CountDownLatch start, Callable<?> call) throws Exception {
        start.await();
        try {
            call.call();
            return "ok";
        } catch (edu.campus.repair.common.error.BizException ex) {
            return ex.reason();
        }
    }
}

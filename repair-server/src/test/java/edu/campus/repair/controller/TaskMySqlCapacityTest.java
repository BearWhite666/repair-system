package edu.campus.repair.controller;

import edu.campus.repair.support.PipelineTestEnvironment;
import org.junit.jupiter.api.Tag;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 在独立的真实 MySQL 库重放工单事务合同。 */
@Tag("mysql")
class TaskMySqlCapacityTest extends TaskCapacityConcurrencyTest {
    /** 注册通过预检的专用库，并完整重放生产迁移。 */
    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        PipelineTestEnvironment.mysql(registry, "tp_task_capacity");
    }
}

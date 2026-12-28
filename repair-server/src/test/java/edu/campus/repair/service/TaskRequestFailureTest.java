package edu.campus.repair.service;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import static org.assertj.core.api.Assertions.assertThat;

/** 确保异常审计保留堆栈但不从数据库诊断中泄露正文或原因链。 */
class TaskRequestFailureTest {
    /** 错误消息、嵌套 cause 和 suppressed 不进入 Loki 的安全堆栈包装。 */
    @Test
    void sanitizesDatabaseFailureButKeepsStack() {
        var failure = new DataIntegrityViolationException("SQL value=PRIVATE_TEXT",
                new IllegalArgumentException("PRIVATE_CAUSE"));
        failure.addSuppressed(new RuntimeException("PRIVATE_SUPPRESSED"));
        var safe = TaskRequestService.sanitizedFailure(failure);
        assertThat(safe.getMessage()).contains("DataIntegrityViolationException").doesNotContain("PRIVATE", "SQL");
        assertThat(safe.getCause()).isNull();
        assertThat(safe.getSuppressed()).isEmpty();
        assertThat(safe.getStackTrace()).containsExactly(failure.getStackTrace());
    }
}

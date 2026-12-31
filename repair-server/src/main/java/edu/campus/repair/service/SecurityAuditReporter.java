package edu.campus.repair.service;

import edu.campus.repair.common.dto.AuditFailure;

/** 在不覆盖原始业务错误的前提下记录最小安全失败摘要的端口。 */
public interface SecurityAuditReporter {
    /**
     * 使用独立短事务记录已知失败；应在业务失败边界调用。
     *
     * @param event 已注册、不含业务内容的失败摘要
     */
    void recordFailure(AuditFailure event);
}

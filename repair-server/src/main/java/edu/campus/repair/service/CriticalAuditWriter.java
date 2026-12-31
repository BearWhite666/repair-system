package edu.campus.repair.service;

import edu.campus.repair.common.dto.AuditEvent;

/** 和关键业务变更同一数据源、同一事务的成功审计端口。 */
public interface CriticalAuditWriter {
    /**
     * 在当前业务事务内追加审计；无活动事务或写入失败时抛出异常。
     *
     * @param event 已注册、最小化的审计事件
     */
    void appendInTransaction(AuditEvent event);
}

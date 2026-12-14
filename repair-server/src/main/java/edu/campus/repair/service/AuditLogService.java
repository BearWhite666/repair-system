package edu.campus.repair.service;

/**
 * 审计日志服务端口。
 */
public interface AuditLogService {
    /**
     * 记录一条审计事件。
     *
     * @param action 动作
     * @param actorId 操作人 ID
     * @param result 结果
     * @param detail 详情
     */
    void record(String action, Long actorId, String result, String detail);
}
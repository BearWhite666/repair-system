package edu.campus.repair.common.dto;

/**
 * 不含业务详情的失败审计输入。
 *
 * @param action 已注册的动作
 * @param resourceType 已注册的资源类型
 * @param resourceId 已知资源编号，无资源时为空
 * @param attemptId 稳定的失败尝试编号
 * @param result 拒绝或失败
 * @param reasonCode 固定原因代码
 */
public record AuditFailure(String action, String resourceType, Long resourceId, String attemptId,
                           String result, String reasonCode) {
}

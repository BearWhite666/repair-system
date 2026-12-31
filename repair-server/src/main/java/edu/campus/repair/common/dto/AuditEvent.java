package edu.campus.repair.common.dto;

import java.util.Map;

/**
 * 同事务关键审计输入；操作人、角色和追踪编号不接受调用方提供的任意字符串。
 *
 * @param action 已注册的动作
 * @param resourceType 已注册的资源类型
 * @param resourceId 资源数据库编号，无资源时为空
 * @param operationId 由资源、提交版本和动作确定的稳定操作编号
 * @param before 已登记的变更前字段
 * @param after 已登记的变更后字段
 */
public record AuditEvent(String action, String resourceType, Long resourceId, String operationId,
                         Map<String, Object> before, Map<String, Object> after) {
}

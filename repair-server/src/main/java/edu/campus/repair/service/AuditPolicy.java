package edu.campus.repair.service;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** 统一登记审计动作与最小字段，拒绝原文、令牌、自由文本和嵌套业务对象。 */
final class AuditPolicy {
    private static final Pattern OPERATION = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9:._-]{0,191}");
    private static final Set<String> KB_ACTIONS = Set.of("KB_CREATE_DRAFT", "KB_UPDATE_DRAFT", "KB_PUBLISH",
            "KB_DISABLE", "KB_RESTORE", "KB_DELETE_DRAFT", "KB_INDEX_REBUILD");
    private static final Set<String> KB_STATUS = Set.of("DRAFT", "PUBLISHED", "DISABLED", "DELETED");
    private static final Set<String> CATEGORY_ACTIONS = Set.of("CATEGORY_CREATE", "CATEGORY_UPDATE", "CATEGORY_ENABLE",
            "CATEGORY_DISABLE", "CATEGORY_DELETE");
    private static final Set<String> AUTH_ACTIONS = Set.of("LOGIN", "LOGOUT", "CHANGE_PASSWORD");
    private static final Set<String> KB_REASONS = Set.of("KB_FORBIDDEN", "KB_NOT_FOUND", "KB_INVALID",
            "KB_CONFLICT", "KB_UNSAFE", "KB_IN_USE", "KB_WRITE_FAILED");
    private static final Set<String> SECURITY_REASONS = Set.of("BAD_CREDENTIALS", "SESSION_REVOKE_FAILED",
            "ACCOUNT_UNAVAILABLE", "PASSWORD_POLICY", "CONCURRENT_UPDATE", "FORBIDDEN", "WRITE_FAILED", "NOT_FOUND", "ACCESS_DENIED", "INVALID_FILTER");

    /** 禁止构造静态校验器。 */
    private AuditPolicy() {
    }

    /** 核验动作、资源和操作标识，不使用输入内容作为异常消息。 */
    static void validate(String action, String resourceType, Long resourceId, String operationId, boolean success) {
        if (action == null || resourceType == null || operationId == null || !OPERATION.matcher(operationId).matches()
                || resourceId != null && resourceId < 1) {
            throw new IllegalArgumentException("invalid audit metadata");
        }
        boolean registered = switch (action) {
            case "KB_INDEX_REBUILD" -> "KB_INDEX".equals(resourceType) && resourceId == null;
            case "AUDIT_EXPORT" -> "AUDIT_LOG".equals(resourceType) && resourceId == null;
            case "AUDIT_ACCESS" -> !success && "AUDIT_LOG".equals(resourceType) && resourceId == null;
            case "SECURITY_WRITE_DENIED" -> !success && resourceId == null
                    && Set.of("KB_ADMIN", "CATEGORY", "AUDIT_LOG").contains(resourceType);
            default -> (KB_ACTIONS.contains(action) && Set.of("KB_FAQ", "KB_ACTION").contains(resourceType)
                            && (!success || resourceId != null))
                    || (CATEGORY_ACTIONS.contains(action) && "CATEGORY".equals(resourceType) && (!success || resourceId != null))
                    || (AUTH_ACTIONS.contains(action) && "USER_ACCOUNT".equals(resourceType) && (!success || resourceId != null));
        };
        if (!registered) {
            throw new IllegalArgumentException("unregistered audit action and resource");
        }
    }

    /** 只生成预先注册字段的确定性投影。 */
    static Map<String, Object> projection(String action, Map<String, Object> fields) {
        Map<String, Object> normalized = new TreeMap<>();
        if (fields == null || fields.isEmpty()) {
            return normalized;
        }
        for (Map.Entry<String, Object> field : fields.entrySet()) {
            String key = field.getKey();
            Object value = field.getValue();
            if (key == null || !allowedField(action, key, value)) {
                throw new IllegalArgumentException("unregistered audit projection");
            }
            if (value instanceof Number number) {
                normalized.put(key, number.longValue());
            } else {
                normalized.put(key, value);
            }
        }
        return normalized;
    }

    /** 验证固定失败原因及结果。 */
    static void validateFailure(String action, String result, String reason) {
        Set<String> reasons = KB_ACTIONS.contains(action) ? KB_REASONS : SECURITY_REASONS;
        if (!("DENIED".equals(result) || "FAILURE".equals(result)) || reason == null || !reasons.contains(reason)) {
            throw new IllegalArgumentException("unregistered audit failure");
        }
    }

    /** 核验动作允许的元数据类型和值域。 */
    private static boolean allowedField(String action, String key, Object value) {
        if (KB_ACTIONS.contains(action)) {
            return switch (key) {
                case "revision", "activeVersion", "draftVersion" -> value == null || integer(value, 0, Long.MAX_VALUE);
                case "status" -> value instanceof String status && KB_STATUS.contains(status);
                default -> false;
            };
        }
        if (CATEGORY_ACTIONS.contains(action)) {
            return switch (key) {
                case "version" -> integer(value, 0, Long.MAX_VALUE);
                case "sortOrder" -> integer(value, Integer.MIN_VALUE, Integer.MAX_VALUE);
                case "status" -> "ENABLED".equals(value) || "DISABLED".equals(value);
                case "textChanged" -> value instanceof Boolean;
                default -> false;
            };
        }
        if ("AUDIT_EXPORT".equals(action)) {
            return switch (key) {
                case "rowCount" -> integer(value, 0, 10000);
                case "rangeDays" -> integer(value, 1, 31);
                default -> false;
            };
        }
        return false;
    }

    /** 仅接受精确整数，不把十进制或自定义对象转换成审计数据。 */
    private static boolean integer(Object value, long min, long max) {
        if (!(value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte)) {
            return false;
        }
        long number = ((Number) value).longValue();
        return number >= min && number <= max;
    }
}

package edu.campus.repair.common.response;

import edu.campus.repair.util.TraceIdUtil;

/**
 * 统一 API 响应，成功与失败都由本类承载。
 *
 * @param code 业务码，0 表示成功
 * @param message 提示信息
 * @param data 业务数据
 * @param traceId 追踪 ID
 * @param <T> 数据类型
 */
public record ApiResponse<T>(int code, String message, T data, String traceId) {
    /**
     * 构造成功响应。
     *
     * @param data 业务数据
     * @return 成功响应
     */
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(BizCode.SUCCESS.code(), "ok", data, TraceIdUtil.current());
    }

    /**
     * 构造失败响应。
     *
     * @param code 业务状态码
     * @param message 提示信息
     * @param traceId 追踪 ID
     * @return 失败响应
     */
    public static <T> ApiResponse<T> error(BizCode code, String message, String traceId) {
        return new ApiResponse<>(code.code(), message, null, traceId);
    }
}
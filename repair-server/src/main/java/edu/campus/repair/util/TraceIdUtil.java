package edu.campus.repair.util;

import org.slf4j.MDC;

import java.util.UUID;

/**
 * traceId 工具：优先读取 MDC，缺失时生成 32 位十六进制。
 */
public final class TraceIdUtil {
    /**
     * 工具类禁止实例化。
     */
    private TraceIdUtil() {
    }

    /**
     * 返回当前 traceId。
     *
     * @return 32 位 traceId
     */
    public static String current() {
        String traceId = MDC.get("traceId");
        return traceId == null ? UUID.randomUUID().toString().replace("-", "") : traceId;
    }
}
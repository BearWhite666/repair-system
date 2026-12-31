package edu.campus.repair.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Enumeration;
import java.util.UUID;
import java.util.regex.Pattern;

/** 在鉴权前为请求生成唯一关联编号，并在结束后恢复线程上下文。 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTraceFilter extends OncePerRequestFilter {
    private static final Pattern W3C = Pattern.compile("00-([a-f0-9]{32})-([a-f0-9]{16})-(?:00|01)");
    /**
     * 使响应头、正文和业务日志共享同一 traceId。
     * @param request 请求
     * @param response 响应
     * @param chain 过滤链
     * @throws ServletException 过滤错误
     * @throws IOException IO 错误
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String previous = MDC.get("traceId");
        String traceId = trace(request);
        MDC.put("traceId", traceId);
        response.setHeader("X-Request-Id", traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            if (previous == null) {
                MDC.remove("traceId");
            } else {
                MDC.put("traceId", previous);
            }
        }
    }

    /** 只接受单个规范 W3C 请求头，忽略 baggage 和任意自声明请求号。 */
    private String trace(HttpServletRequest request) {
        Enumeration<String> headers = request.getHeaders("traceparent");
        if (headers != null && headers.hasMoreElements()) {
            String value = headers.nextElement();
            if (value.length() == 55 && !headers.hasMoreElements()) {
                var match = W3C.matcher(value);
                if (match.matches() && !"0".repeat(32).equals(match.group(1)) && !"0".repeat(16).equals(match.group(2))) {
                    return match.group(1);
                }
            }
        }
        return UUID.randomUUID().toString().replace("-", "");
    }
}

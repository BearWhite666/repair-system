package edu.campus.repair.controller;

import edu.campus.repair.filter.RequestTraceFilter;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;

/** 直接验证请求头边界和线程上下文的恢复，无网络连接。 */
class RequestTraceFilterTest {
    private static final String TRACE = "1234567890abcdef1234567890abcdef";
    private static final String GOOD = "00-" + TRACE + "-abcdef1234567890-01";

    /** 合法单头传播；重复、全零和任意字符串回退为新编号。 */
    @Test
    void validatesAndRestoresTrace() throws Exception {
        String previous = MDC.get("traceId");
        MDC.put("traceId", "previous");
        try {
            assertThat(apply(GOOD)).isEqualTo(TRACE);
            assertThat(apply(GOOD, GOOD)).isNotEqualTo(TRACE);
            assertThat(apply("00-" + "0".repeat(32) + "-abcdef1234567890-01")).isNotEqualTo("0".repeat(32));
            assertThat(apply("untrusted")).matches("[0-9a-f]{32}");
            assertThat(MDC.get("traceId")).isEqualTo("previous");
        } finally {
            if (previous == null) {
                MDC.remove("traceId");
            } else {
                MDC.put("traceId", previous);
            }
        }
    }

    /** 验证响应和调用链必须使用同一个编号。 */
    private String apply(String... headers) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (String value : headers) {
            request.addHeader("traceparent", value);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        new RequestTraceFilter().doFilter(request, response,
                (req, resp) -> assertThat(MDC.get("traceId")).isEqualTo(response.getHeader("X-Request-Id")));
        return response.getHeader("X-Request-Id");
    }
}

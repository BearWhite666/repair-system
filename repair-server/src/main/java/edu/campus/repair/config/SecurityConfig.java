package edu.campus.repair.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AuditFailure;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.filter.JwtAuthFilter;
import edu.campus.repair.util.TraceIdUtil;
import edu.campus.repair.service.SecurityAuditReporter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;

/**
 * Spring Security 配置：无状态 JWT、管理员路径角色限制与统一 401/403 响应。
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final JwtAuthFilter jwtAuthFilter;
    private final ObjectMapper objectMapper;
    private final SecurityAuditReporter securityAudit;

    /**
     * 配置安全过滤器链。
     *
     * @param http HttpSecurity
     * @return 过滤器链
     * @throws Exception 配置异常
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/login", "/actuator/health", "/actuator/info", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/ws").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/telemetry/client-errors").permitAll()
                        // 仅这三个回环工具回调由控制器校验短期活动能力，不允许其他内部路径匿名。
                        .requestMatchers(HttpMethod.POST, "/api/assistant/internal/faq-search",
                                "/api/assistant/internal/report-options", "/api/assistant/internal/report-draft").permitAll()
                        .requestMatchers("/api/admin/emergencies", "/api/admin/emergencies/**").authenticated()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(handler -> handler
                        .authenticationEntryPoint((request, response, ex) -> {
                                recordDenied(request);
                                write(response, BizCode.UNAUTHORIZED, "TOKEN_INVALID: 登录已失效");
                            })
                         .accessDeniedHandler((request, response, ex) -> {
                                recordDenied(request);
                                write(response, BizCode.FORBIDDEN, "FORBIDDEN: 无权限");
                            })
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** 固定受控入口的拒绝摘要，不记录任意 URI 或认证凭证。 */
    private void recordDenied(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        String action = "SECURITY_WRITE_DENIED";
        String resource = null;
        if (path.matches("/api/admin/audit-logs(?:/[0-9]{1,19}|/export)?")
                || path.matches("/api/admin/diagnostics/(lookup|status)")) {
            action = "AUDIT_ACCESS";
            resource = "AUDIT_LOG";
        } else if (Set.of("POST", "PUT", "PATCH", "DELETE").contains(method)) {
            if (path.matches("/api/admin/categories(?:/[0-9]{1,19}(?:/status)?)?")) {
                resource = "CATEGORY";
            } else if (path.equals("/api/admin/kb") || path.startsWith("/api/admin/kb/")) {
                resource = "KB_ADMIN";
            }
        }
        if (resource != null) {
            securityAudit.recordFailure(new AuditFailure(action, resource, null,
                    UUID.randomUUID().toString(), "DENIED", "ACCESS_DENIED"));
        }
    }

    /**
     * 写出统一错误响应。
     *
     * @param response HTTP 响应
     * @param code 业务状态码
     * @param message 提示
     * @throws IOException IO 异常
     */
    private void write(HttpServletResponse response, BizCode code, String message) throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(code, message, TraceIdUtil.current()));
    }
}
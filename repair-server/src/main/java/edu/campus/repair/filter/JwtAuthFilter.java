package edu.campus.repair.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.security.JwtAuthenticationException;
import edu.campus.repair.common.security.JwtClaims;
import edu.campus.repair.common.security.TokenStore;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.service.AuthService;
import edu.campus.repair.util.JwtUtil;
import edu.campus.repair.util.TraceIdUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * JWT 认证过滤器：解析 Bearer、校验 Redis allowlist 与 tokenVersion、加载权限、处理首登限制。
 */
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;
    private final TokenStore tokenStore;
    private final UserAccountMapper userAccountMapper;
    private final AuthService authService;
    private final ObjectMapper objectMapper;

    /**
     * 登录、健康检查与错误页不进入 JWT 过滤。
     *
     * @param request HTTP 请求
     * @return 是否跳过
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/api/auth/login")
                || path.startsWith("/actuator/health")
                || path.equals("/error");
    }

    /**
     * 解析 token、建立 SecurityContext，并拦截首登未改密。
     *
     * @param request HTTP 请求
     * @param response HTTP 响应
     * @param chain 过滤器链
     * @throws ServletException Servlet 异常
     * @throws IOException IO 异常
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }

        try {
            JwtClaims claims = jwtUtil.parse(header.substring(7));
            if (!tokenStore.isActive(claims.jti(), claims.userId())) {
                throw new JwtAuthenticationException("token expired or revoked");
            }
            UserAccount user = userAccountMapper.selectById(claims.userId());
            if (user == null || !user.isActive() || user.getTokenVersion() != claims.tokenVersion()) {
                throw new JwtAuthenticationException("token revoked");
            }

            CurrentUser currentUser = authService.currentUser(claims.userId());
            List<SimpleGrantedAuthority> authorities = new ArrayList<>();
            currentUser.roles().forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
            currentUser.permissions().forEach(permission -> authorities.add(new SimpleGrantedAuthority(permission)));
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(currentUser, null, authorities)
            );

            if (currentUser.mustChangePassword() && !isPasswordChangeAllowed(request.getRequestURI())) {
                writeError(response, BizCode.PASSWORD_CHANGE_REQUIRED, "PASSWORD_CHANGE_REQUIRED: 请先修改初始密码");
                return;
            }
        } catch (DataAccessException ex) {
            SecurityContextHolder.clearContext();
            writeError(response, BizCode.INTERNAL, "AUTH_STORE_UNAVAILABLE: 认证服务暂不可用");
            return;
        } catch (JwtAuthenticationException | BizException ex) {
            SecurityContextHolder.clearContext();
            writeError(response, BizCode.UNAUTHORIZED, "TOKEN_INVALID: 登录已失效");
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * 判断首登未改密时允许访问的路径。
     *
     * @param path 请求路径
     * @return 是否允许
     */
    private boolean isPasswordChangeAllowed(String path) {
        return path.equals("/api/auth/change-password")
                || path.equals("/api/auth/logout")
                || path.equals("/api/auth/me");
    }

    /**
     * 写出统一错误响应。
     *
     * @param response HTTP 响应
     * @param code 业务状态码
     * @param message 提示
     * @throws IOException IO 异常
     */
    private void writeError(HttpServletResponse response, BizCode code, String message) throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(code, message, TraceIdUtil.current()));
    }
}
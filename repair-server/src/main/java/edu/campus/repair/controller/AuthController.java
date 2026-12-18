package edu.campus.repair.controller;

import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.dto.ChangePasswordRequest;
import edu.campus.repair.common.dto.ClientContext;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.security.JwtClaims;
import edu.campus.repair.common.dto.LoginCommand;
import edu.campus.repair.common.dto.LoginRequest;
import edu.campus.repair.common.dto.LoginResult;
import edu.campus.repair.service.AuthService;
import edu.campus.repair.util.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口：登录、登出、当前用户、首登改密。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final JwtUtil jwtUtil;

    /**
     * 登录并返回 JWT。
     *
     * @param request 登录请求
     * @param http HTTP 请求
     * @return 登录结果
     */
    @PostMapping("/login")
    public ApiResponse<LoginResult> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        LoginResult result = authService.login(
                new LoginCommand(request.employeeNo(), request.password()),
                clientContext(http)
        );
        return ApiResponse.ok(result);
    }

    /**
     * 登出：删除 Redis allowlist 中的 jti、写审计；客户端同时丢弃 token。
     *
     * @param user 当前用户
     * @param authorization Authorization 头
     * @return 统一响应，`data` 为空
     */
    @PostMapping("/logout")
    public ApiResponse<Void> logout(
            @AuthenticationPrincipal CurrentUser user,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        if (authorization != null && authorization.startsWith("Bearer ")) {
            JwtClaims claims = jwtUtil.parse(authorization.substring(7));
            authService.logout(user.id(), claims.jti());
        }
        return ApiResponse.ok(null);
    }

    /**
     * 返回当前用户、角色与权限。
     *
     * @param user 当前用户
     * @return 当前用户
     */
    @GetMapping("/me")
    public ApiResponse<CurrentUser> me(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(authService.currentUser(user.id()));
    }

    /**
     * 修改密码并返回新 token。
     *
     * @param user 当前用户
     * @param request 改密请求
     * @return 新登录结果
     */
    @PostMapping("/change-password")
    public ApiResponse<LoginResult> changePassword(
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        return ApiResponse.ok(authService.changePassword(user.id(), request.oldPassword(), request.newPassword()));
    }

    /**
     * 从请求构造客户端上下文。
     *
     * @param request HTTP 请求
     * @return 客户端上下文
     */
    private ClientContext clientContext(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded == null || forwarded.isBlank() ? request.getRemoteAddr() : forwarded.split(",")[0].trim();
        return new ClientContext(ip, request.getHeader("User-Agent"));
    }
}
package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.LoginRequest;
import edu.campus.repair.common.security.DataScope;
import edu.campus.repair.common.security.JwtClaims;
import edu.campus.repair.common.security.TokenStore;
import edu.campus.repair.entity.AccountStatus;
import edu.campus.repair.entity.Permission;
import edu.campus.repair.entity.Role;
import edu.campus.repair.entity.RoleCode;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.entity.UserProfile;
import edu.campus.repair.mapper.PermissionMapper;
import edu.campus.repair.mapper.RoleMapper;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.mapper.UserProfileMapper;
import edu.campus.repair.service.DataScopeGuard;
import edu.campus.repair.util.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 认证接口契约测试（H2 内存库）：过滤链 + 数据范围的三角色契约与首登限制（TC-auth-P-01）。
 */
@SpringBootTest
@org.springframework.context.annotation.Import(edu.campus.repair.support.IsolatedTokenStoreConfig.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerTest {
    private static final String PASSWORD = "TestPass1!";
    private static final String INITIAL_PASSWORD = "Init#12345";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserAccountMapper userAccountMapper;
    @Autowired
    private UserProfileMapper userProfileMapper;
    @Autowired
    private RoleMapper roleMapper;
    @Autowired
    private PermissionMapper permissionMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private TokenStore tokenStore;

    /**
     * 每个用例前清空并重建最小测试数据。
     */
    @BeforeEach
    void setUp() {
        userProfileMapper.delete(null);
        userAccountMapper.delete(null);
        roleMapper.delete(null);
        permissionMapper.delete(null);

        Permission reportCreate = permission("REPORT_CREATE", "提交报修");
        Permission viewSelf = permission("TICKET_VIEW_SELF", "查看本人工单");
        Permission taskViewSelf = permission("TASK_VIEW_SELF", "查看本人任务");
        Permission viewAll = permission("TICKET_VIEW_ALL", "查看全部工单");
        Permission userManage = permission("USER_MANAGE", "用户管理");

        Role reporter = role(RoleCode.REPORTER, "报修人", Set.of(reportCreate, viewSelf));
        Role worker = role(RoleCode.WORKER, "维修工", Set.of(taskViewSelf));
        Role admin = role(RoleCode.ADMIN, "管理员", Set.of(viewAll, userManage));

        createUser("reporter1", PASSWORD, false, reporter, "张三");
        createUser("worker1", PASSWORD, false, worker, "王五");
        createUser("admin1", PASSWORD, false, admin, "赵六");
        createUser("first1", INITIAL_PASSWORD, true, reporter, "李四");
    }

    /**
     * 三种角色进入过滤链后，`/me` 返回本角色权限，数据范围与角色一致。
     *
     * @return 用例数据
     */
    public static Stream<Arguments> roleCases() {
        return Stream.of(
                Arguments.of("reporter1", DataScope.SELF_REPORTED, List.of("REPORT_CREATE", "TICKET_VIEW_SELF")),
                Arguments.of("worker1", DataScope.ASSIGNED_OR_CO_ASSIGNED, List.of("TASK_VIEW_SELF")),
                Arguments.of("admin1", DataScope.ALL, List.of("REPORT_CREATE", "TICKET_VIEW_SELF", "TASK_VIEW_SELF", "TICKET_VIEW_ALL", "USER_MANAGE"))
        );
    }

    /**
     * 无管理员角色的账号。
     *
     * @return 登录名
     */
    public static Stream<String> nonAdminUsers() {
        return Stream.of("reporter1", "worker1");
    }

    /**
     * 登录后可获取当前用户与角色。
     *
     * @throws Exception 测试异常
     */
    @Test
    void loginAndMe() throws Exception {
        String token = login("reporter1", PASSWORD);

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value("reporter1"))
                .andExpect(jsonPath("$.data.displayName").value("张三"))
                .andExpect(jsonPath("$.data.roles[0]").value("REPORTER"))
                .andExpect(jsonPath("$.data.profileEnabled").value(true));
    }

    /**
     * 错误密码返回 40101。
     *
     * @throws Exception 测试异常
     */
    @Test
    void wrongPasswordReturns40101() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employeeNo":"2026031700001","password":"WrongPass1!"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    /**
     * 首登未改密时仅放行改密接口。
     *
     * @throws Exception 测试异常
     */
    @Test
    void firstLoginIsRestrictedToPasswordChange() throws Exception {
        String token = login("first1", INITIAL_PASSWORD);

        mockMvc.perform(get("/api/tickets").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));

        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"oldPassword":"Init#12345","newPassword":"NewPass1!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.user.mustChangePassword").value(false))
                .andExpect(jsonPath("$.data.user.profileEnabled").value(true));
    }

    /**
     * 登出与其他接口一致，返回 200 的统一响应包络。
     *
     * @throws Exception 测试异常
     */
    @Test
    void logoutReturnsUnifiedResponse() throws Exception {
        String token = login("reporter1", PASSWORD);

        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("ok"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    /**
     * 登录后 token 的 jti 进入 allowlist。
     *
     * @throws Exception 测试异常
     */
    @Test
    void loginStoresTokenInAllowlist() throws Exception {
        String token = login("reporter1", PASSWORD);
        JwtClaims claims = jwtUtil.parse(token);

        assertThat(tokenStore.isActive(claims.jti(), claims.userId())).isTrue();
    }

    /**
     * Redis allowlist 中没有 jti 时，有效签名 token 也返回 40101。
     *
     * @throws Exception 测试异常
     */
    @Test
    void tokenMissingFromAllowlistIsRejected() throws Exception {
        String token = login("reporter1", PASSWORD);
        JwtClaims claims = jwtUtil.parse(token);
        tokenStore.delete(claims.jti());

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    /**
     * 登出删除当前 jti，旧 token 再访问返回 40101。
     *
     * @throws Exception 测试异常
     */
    @Test
    void logoutRemovesTokenFromAllowlist() throws Exception {
        String token = login("reporter1", PASSWORD);
        JwtClaims claims = jwtUtil.parse(token);

        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        assertThat(tokenStore.isActive(claims.jti(), claims.userId())).isFalse();
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    /**
     * 每种角色拿到的权限码与数据范围只对应本角色。
     *
     * @param username 登录名
     * @param scope 数据范围
     * @param permissions 权限码
     * @throws Exception 测试异常
     */
    @ParameterizedTest(name = "角色契约 #{index}：{0} → 范围 {1}")
    @MethodSource("roleCases")
    void roleGetsOwnPermissionsAndDataScope(String username, DataScope scope, List<String> permissions) throws Exception {
        String token = login(username, PASSWORD);

        String body = mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        CurrentUser currentUser = objectMapper.treeToValue(objectMapper.readTree(body).path("data"), CurrentUser.class);

        assertThat(currentUser.username()).isEqualTo(username);
        assertThat(currentUser.permissions()).containsExactlyInAnyOrderElementsOf(permissions);
        assertThat(new DataScopeGuard().scopeOf(currentUser)).isEqualTo(scope);
    }

    /**
     * 报修人与维修工不能访问管理员接口。
     *
     * @param username 登录名
     * @throws Exception 测试异常
     */
    @ParameterizedTest(name = "越权 #{index}：{0} 调管理员接口 → 40301")
    @MethodSource("nonAdminUsers")
    void nonAdminCannotAccessAdminApi(String username) throws Exception {
        String token = login(username, PASSWORD);

        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    /**
     * 管理员进入管理端路径时不被 401/403 拦截。
     *
     * @throws Exception 测试异常
     */
    @Test
    void adminIsNotForbiddenFromAdminArea() throws Exception {
        String token = login("admin1", PASSWORD);

        int status = mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse()
                .getStatus();

        assertThat(status).isNotIn(401, 403);
    }

    /**
     * 改密后旧密码失效、新密码可登录。
     *
     * @throws Exception 测试异常
     */
    @Test
    void changePasswordInvalidatesOldPassword() throws Exception {
        String token = login("reporter1", PASSWORD);

        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"oldPassword":"TestPass1!","newPassword":"NewPass1!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employeeNo":"2026031700001","password":"TestPass1!"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        String newToken = login("reporter1", "NewPass1!");
        assertThat(newToken).isNotBlank();
    }


    /**
     * 登录并返回 token。
     *
     * @param username 登录名
     * @param password 密码
     * @return token
     * @throws Exception 测试异常
     */
    private String login(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(testNumber(username), password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.user.profileEnabled").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(body).path("data").path("token").asText();
    }

    /**
     * 写入权限。
     *
     * @param code 权限码
     * @param name 名称
     * @return 权限
     */
    private Permission permission(String code, String name) {
        Permission permission = new Permission();
        permission.setCode(code);
        permission.setName(name);
        permissionMapper.insert(permission);
        return permission;
    }

    /**
     * 写入角色并绑定权限。
     *
     * @param code 角色码
     * @param name 名称
     * @param permissions 权限集合
     * @return 角色
     */
    private Role role(RoleCode code, String name, Set<Permission> permissions) {
        Role role = new Role();
        role.setCode(code);
        role.setName(name);
        role.setPermissions(new LinkedHashSet<>(permissions));
        roleMapper.insert(role);
        permissions.forEach(permission -> roleMapper.insertRolePermission(role.getId(), permission.getId()));
        return role;
    }

    /**
     * 写入账号与资料。
     *
     * @param username 登录名
     * @param password 密码
     * @param mustChangePassword 是否首登改密
     * @param role 角色
     * @param displayName 姓名
     */
    private void createUser(String username, String password, boolean mustChangePassword, Role role, String displayName) {
        UserAccount user = new UserAccount();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus(AccountStatus.ACTIVE);
        user.setMustChangePassword(mustChangePassword);
        userAccountMapper.insert(user);
        userAccountMapper.insertUserRole(user.getId(), role.getId());

        UserProfile profile = new UserProfile();
        profile.setUserId(user.getId());
        profile.setDisplayName(displayName);
        profile.setEmployeeNo(testNumber(username));
        userProfileMapper.insert(profile);
    }

    /** Stable numeric login fixture for each test account. */
    private static String testNumber(String username) {
        return "reporter1".equals(username) ? "2026031700001"
                : "202" + String.format(java.util.Locale.ROOT, "%010d", Integer.toUnsignedLong(username.hashCode()));
    }
}

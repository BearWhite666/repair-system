package edu.campus.repair.config;

import edu.campus.repair.entity.AccountStatus;
import edu.campus.repair.entity.Role;
import edu.campus.repair.entity.RoleCode;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.entity.UserProfile;
import edu.campus.repair.mapper.RoleMapper;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.mapper.UserProfileMapper;
import edu.campus.repair.mapper.UserAdminRepository;
import edu.campus.repair.service.UserNumberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 管理员引导：库中没有管理员账号时创建初始管理员。
 */
@Component
@Profile("!test")
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserAccountMapper userAccountMapper;
    private final UserProfileMapper userProfileMapper;
    private final RoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final String adminUsername;
    private final String adminPassword;
    private final UserAdminRepository repository;
    private final UserNumberService numbers;
    private final String organizationCode;
    private final int startYear;

    /**
     * 构造管理员引导。
     *
     * @param userAccountMapper 账号 Mapper
     * @param userProfileMapper 资料 Mapper
     * @param roleMapper 角色 Mapper
     * @param passwordEncoder 密码编码器
     * @param adminUsername 管理员登录名
     * @param adminPassword 管理员初始密码
     */
    public AdminBootstrap(
            UserAccountMapper userAccountMapper,
            UserProfileMapper userProfileMapper,
            RoleMapper roleMapper,
            PasswordEncoder passwordEncoder,
            UserAdminRepository repository,
            UserNumberService numbers,
            @Value("${app.bootstrap.admin-org-code:}") String organizationCode,
            @Value("${app.bootstrap.admin-start-year:0}") int startYear,
            @Value("${app.bootstrap.admin-username:admin}") String adminUsername,
            @Value("${app.bootstrap.admin-password:Admin@12345}") String adminPassword
    ) {
        this.userAccountMapper = userAccountMapper;
        this.userProfileMapper = userProfileMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
        this.repository = repository;
        this.numbers = numbers;
        this.organizationCode = organizationCode;
        this.startYear = startYear;
    }

    /**
     * 启动时确保管理员存在。
     *
     * @param args 启动参数
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (roleMapper.countAdministrators() > 0) {
            return;
        }
        Role adminRole = roleMapper.selectByCode(RoleCode.ADMIN);
        if (adminRole == null) {
            throw new IllegalStateException("ADMIN role is not seeded");
        }

        if (startYear < 1000 || startYear > java.time.Year.now().getValue()) {
            throw new IllegalStateException("Configure a valid ADMIN_START_YEAR for the first administrator");
        }
        if (!organizationCode.matches("[0-9]{4}")) {
            throw new IllegalStateException("Configure the four-digit ADMIN_ORG_CODE for the first administrator");
        }
        var organization = repository.organization(organizationCode).orElseThrow(
                () -> new IllegalStateException("The configured ADMIN_ORG_CODE is not enabled"));
        String number = numbers.issue(organization, "STAFF", startYear);
        UserAccount admin = new UserAccount();
        admin.setUsername(adminUsername);
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.setStatus(AccountStatus.ACTIVE);
        admin.setMustChangePassword(true);
        userAccountMapper.insert(admin);
        userAccountMapper.insertUserRole(admin.getId(), adminRole.getId());

        UserProfile profile = new UserProfile();
        profile.setUserId(admin.getId());
        profile.setDisplayName("系统管理员");
        profile.setEmployeeNo(number);
        profile.setDepartment(organization.departmentName());
        userProfileMapper.insert(profile);
        repository.saveIssuance(admin.getId(), organization, "STAFF", startYear, null);

        log.warn("bootstrap admin '{}' created; change ADMIN_INITIAL_PASSWORD before production", adminUsername);
    }
}
package edu.campus.repair.config;

import edu.campus.repair.entity.AccountStatus;
import edu.campus.repair.entity.Role;
import edu.campus.repair.entity.RoleCode;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.entity.UserProfile;
import edu.campus.repair.mapper.RoleMapper;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.mapper.UserProfileMapper;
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
            @Value("${app.bootstrap.admin-username:admin}") String adminUsername,
            @Value("${app.bootstrap.admin-password:Admin@12345}") String adminPassword
    ) {
        this.userAccountMapper = userAccountMapper;
        this.userProfileMapper = userProfileMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    /**
     * 启动时确保管理员存在。
     *
     * @param args 启动参数
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userAccountMapper.countByUsername(adminUsername) > 0) {
            return;
        }
        Role adminRole = roleMapper.selectByCode(RoleCode.ADMIN);
        if (adminRole == null) {
            throw new IllegalStateException("ADMIN role is not seeded");
        }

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
        profile.setEmployeeNo("ADMIN001");
        userProfileMapper.insert(profile);

        log.warn("bootstrap admin '{}' created; change ADMIN_INITIAL_PASSWORD before production", adminUsername);
    }
}
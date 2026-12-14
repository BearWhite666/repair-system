package edu.campus.repair.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;

/**
 * 通用 Bean 配置。
 */
@Configuration
public class AppConfig {
    /**
     * BCrypt 密码编码器，cost 12。
     *
     * @return 密码编码器
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /**
     * UTC 时钟。
     *
     * @return 时钟
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
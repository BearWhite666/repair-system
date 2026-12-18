package edu.campus.repair.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Faster hashes for synthetic volume tests; not used outside this test context. */
@TestConfiguration
public class FastFixturePasswords {
    /** BCrypt with its minimum cost for test fixtures only. */
    @Bean
    @Primary
    public PasswordEncoder fixturePasswordEncoder() {
        return new BCryptPasswordEncoder(4);
    }
}

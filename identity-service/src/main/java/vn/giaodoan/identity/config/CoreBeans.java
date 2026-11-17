package vn.giaodoan.identity.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Bean dùng chung: đồng hồ (thay được trong test) và bộ băm mật khẩu BCrypt cost 10 (cùng cost với Admin ở V2). */
@Configuration
public class CoreBeans {

    private static final int BCRYPT_COST = 10;

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(BCRYPT_COST);
    }
}

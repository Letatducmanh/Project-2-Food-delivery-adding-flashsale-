package vn.giaodoan.identity.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Bean {@code PasswordEncoder} là BCrypt cost 10, cùng cost với mật khẩu Admin ở V2. */
class PasswordEncoderTest extends IdentityIntegrationTest {

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void isBCryptWithCost10() {
        assertThat(passwordEncoder).isInstanceOf(BCryptPasswordEncoder.class);
        assertThat(passwordEncoder.encode("Abcdef12")).startsWith("$2a$10$");
    }

    @Test
    void matchesAdminPasswordFromV2() {
        String adminHash = jdbc.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?", String.class, ADMIN_EMAIL);

        assertThat(passwordEncoder.matches("Admin@123", adminHash)).isTrue();
        assertThat(passwordEncoder.matches("Admin@124", adminHash)).isFalse();
    }

    @Test
    void sameInputGivesDifferentHashes() {
        assertThat(passwordEncoder.encode("Abcdef12")).isNotEqualTo(passwordEncoder.encode("Abcdef12"));
    }
}

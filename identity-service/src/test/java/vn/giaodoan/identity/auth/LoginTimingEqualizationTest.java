package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.giaodoan.identity.config.SecurityProperties;
import vn.giaodoan.identity.session.RefreshTokenGenerator;
import vn.giaodoan.identity.session.RefreshTokenRepository;
import vn.giaodoan.identity.user.Role;
import vn.giaodoan.identity.user.RoleCode;
import vn.giaodoan.identity.user.User;
import vn.giaodoan.identity.user.UserRepository;
import vn.giaodoan.identity.web.ApiException;
import vn.giaodoan.identity.web.ClientInfo;
import vn.giaodoan.identity.web.ErrorCode;

/**
 * FR-012: mỗi nhánh (email không tồn tại, mật khẩu quá dài, email tồn tại) thực hiện đúng một lần so sánh BCrypt,
 * nên thời gian xử lý không để lộ email có tồn tại hay không. Kiểm cấu trúc (số lần gọi {@code matches}), không
 * đo thời gian.
 */
class LoginTimingEqualizationTest {

    private static final String DUMMY_HASH = "$2a$10$dummydummydummydummydummydummydummydummydummydummydummy12";
    private static final String REAL_HASH = "$2a$10$realrealrealrealrealrealrealrealrealrealrealrealreal12";
    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final UserRepository users = mock(UserRepository.class);
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final AccessTokenService accessTokens = mock(AccessTokenService.class);
    private final RefreshTokenGenerator generator = mock(RefreshTokenGenerator.class);

    private LoginService service;

    @BeforeEach
    void setUp() {
        when(encoder.encode(anyString())).thenReturn(DUMMY_HASH);
        SecurityProperties properties = new SecurityProperties(
                Duration.ofMinutes(15), Duration.ofDays(7), Duration.ofSeconds(60), null);
        service = new LoginService(users, tokens, encoder, accessTokens, generator, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private User existingUser() {
        Role role = mock(Role.class);
        when(role.getCode()).thenReturn(RoleCode.CUSTOMER);
        User user = User.register("A", "khach@example.com", "0901234567", REAL_HASH, role, NOW);
        when(users.findByEmail("khach@example.com")).thenReturn(Optional.of(user));
        return user;
    }

    private void assertInvalidCredentials(String email, String password) {
        assertThatThrownBy(() -> service.login(new LoginRequest(email, password), new ClientInfo(null, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    }

    @Test
    void unknownEmailStillComparesOnceAgainstTheDummyHash() {
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());

        assertInvalidCredentials("khong-co@example.com", "Matkhau123");

        verify(encoder, times(1)).matches(any(), any());
        verify(encoder).matches("Matkhau123", DUMMY_HASH);
    }

    @Test
    void passwordLongerThan64ComparesOnceAgainstTheDummyHashNeverTheRealOne() {
        existingUser();
        String longPassword = "a1".repeat(40);

        assertInvalidCredentials("khach@example.com", longPassword);

        verify(encoder, times(1)).matches(any(), any());
        verify(encoder).matches(eq(longPassword), eq(DUMMY_HASH));
        verify(encoder, never()).matches(any(), eq(REAL_HASH));
    }

    @Test
    void existingEmailComparesOnceAgainstTheRealHash() {
        existingUser();
        when(encoder.matches("SaiMatKhau9", REAL_HASH)).thenReturn(false);

        assertInvalidCredentials("khach@example.com", "SaiMatKhau9");

        verify(encoder, times(1)).matches(any(), any());
        verify(encoder).matches("SaiMatKhau9", REAL_HASH);
    }

    @Test
    void theDummyHashIsBuiltOnceAtStartupNotPerLogin() {
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());

        assertInvalidCredentials("a@example.com", "Matkhau123");
        assertInvalidCredentials("b@example.com", "Matkhau123");

        verify(encoder, times(1)).encode(anyString());
    }
}

package vn.giaodoan.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import vn.giaodoan.identity.auth.AccessTokenService;

/**
 * Khóa dev do {@code scripts/gen-dev-keys.ps1} sinh vào {@code secrets/} (ngoài Git). Bỏ qua nếu chưa có:
 * máy khác hoặc CI không có khóa dev.
 */
class DevKeyFileTest {

    /** Thư mục làm việc của test là thư mục module, nên {@code secrets/} nằm ở thư mục cha. */
    private static final Path PRIVATE_KEY = Path.of("..", "secrets", "jwt-private.pem");
    private static final Path PUBLIC_KEY = Path.of("..", "secrets", "jwt-public.pem");

    @Test
    void tokenSignedWithDevPrivateKeyVerifiesWithDevPublicKey() throws IOException {
        assumeTrue(Files.exists(PRIVATE_KEY) && Files.exists(PUBLIC_KEY), "chưa có secrets/jwt-*.pem");

        SecurityProperties properties = new SecurityProperties(
                Duration.ofMinutes(15), Duration.ofDays(7), Duration.ofSeconds(60), new FileSystemResource(PRIVATE_KEY));
        JwtKeyConfig config = new JwtKeyConfig();
        AccessTokenService service = new AccessTokenService(
                config.jwtEncoder(config.jwtSigningKey(properties)), properties, Clock.systemUTC());

        RSAPublicKey publicKey;
        try (InputStream in = Files.newInputStream(PUBLIC_KEY)) {
            publicKey = RsaKeyConverters.x509().convert(in);
        }
        Jwt jwt = NimbusJwtDecoder.withPublicKey(publicKey).build()
                .decode(service.issue(5L, List.of("CUSTOMER")).token());

        assertThat(jwt.getSubject()).isEqualTo("5");
        assertThat(jwt.getHeaders().get("alg")).isEqualTo("RS256");
    }
}

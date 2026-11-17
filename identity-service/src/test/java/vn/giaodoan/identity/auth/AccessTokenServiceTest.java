package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import vn.giaodoan.identity.config.SecurityProperties;

/** Hợp đồng token của 001 (contracts/auth-token.md): RS256, đúng năm claim, sống 15 phút. */
class AccessTokenServiceTest {

    /** Có phần nano giây để kiểm {@code iat} bị cắt về giây nguyên. */
    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00.123456789Z");

    private final KeyPair keyPair = newKeyPair();
    private final AccessTokenService service = serviceSignedWith(keyPair);

    private static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static AccessTokenService serviceSignedWith(KeyPair keyPair) {
        NimbusJwtEncoder encoder = NimbusJwtEncoder
                .withKeyPair((RSAPublicKey) keyPair.getPublic(), (RSAPrivateKey) keyPair.getPrivate()).build();
        SecurityProperties properties = new SecurityProperties(
                Duration.ofMinutes(15), Duration.ofDays(7), Duration.ofSeconds(60), null);
        return new AccessTokenService(encoder, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** Bộ giải mã chỉ kiểm chữ ký: thời gian cố định của test không liên quan tới đồng hồ thật. */
    private static JwtDecoder decoderFor(KeyPair keyPair) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) keyPair.getPublic()).build();
        decoder.setJwtValidator(token -> OAuth2TokenValidatorResult.success());
        return decoder;
    }

    @Test
    void headerAlgorithmIsRs256() {
        IssuedAccessToken issued = service.issue(42L, List.of("CUSTOMER"));

        Jwt jwt = decoderFor(keyPair).decode(issued.token());

        assertThat(jwt.getHeaders().get("alg")).isEqualTo("RS256");
    }

    @Test
    void claimsAreExactlyTheFiveOfTheContract() {
        IssuedAccessToken issued = service.issue(42L, List.of("CUSTOMER", "MERCHANT"));

        Jwt jwt = decoderFor(keyPair).decode(issued.token());

        assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("sub", "roles", "jti", "iat", "exp");
        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("CUSTOMER", "MERCHANT");
        assertThat(UUID.fromString(jwt.getId())).isNotNull();
    }

    @Test
    void expiresFifteenMinutesAfterIssue() {
        IssuedAccessToken issued = service.issue(7L, List.of("ADMIN"));

        Jwt jwt = decoderFor(keyPair).decode(issued.token());

        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()).toSeconds()).isEqualTo(900);
        assertThat(issued.expiresInSeconds()).isEqualTo(900);
    }

    @Test
    void issuedAtIsWholeSecondsEvenWhenClockHasNanos() {
        IssuedAccessToken issued = service.issue(7L, List.of("CUSTOMER"));

        String payload = new String(
                Base64.getUrlDecoder().decode(issued.token().split("\\.")[1]), StandardCharsets.UTF_8);

        assertThat(payload).containsPattern("\"iat\":\\d+[,}]").containsPattern("\"exp\":\\d+[,}]");
        Jwt jwt = decoderFor(keyPair).decode(issued.token());
        assertThat(jwt.getIssuedAt()).isEqualTo(Instant.parse("2026-11-17T10:00:00Z"));
        assertThat(jwt.getExpiresAt()).isEqualTo(Instant.parse("2026-11-17T10:15:00Z"));
    }

    @Test
    void twoIssuesHaveDifferentJti() {
        Jwt first = decoderFor(keyPair).decode(service.issue(1L, List.of("CUSTOMER")).token());
        Jwt second = decoderFor(keyPair).decode(service.issue(1L, List.of("CUSTOMER")).token());

        assertThat(first.getId()).isNotEqualTo(second.getId());
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejectedByThePublicKeyDecoder() {
        IssuedAccessToken issued = serviceSignedWith(newKeyPair()).issue(1L, List.of("CUSTOMER"));

        assertThatThrownBy(() -> decoderFor(keyPair).decode(issued.token())).isInstanceOf(JwtException.class);
    }
}

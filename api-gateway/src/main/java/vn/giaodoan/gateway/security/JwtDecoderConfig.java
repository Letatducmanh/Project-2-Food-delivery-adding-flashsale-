package vn.giaodoan.gateway.security;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.interfaces.RSAPublicKey;
import java.util.Set;

import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

/**
 * Bộ giải mã JWT duy nhất của hệ thống (contracts/auth-token.md mục 1 và 2): chỉ nhận chữ ký {@code RS256}
 * bằng khóa công khai, kiểm tra {@code exp}/{@code nbf} mặc định, và bắt buộc có {@code sub}, {@code jti},
 * {@code iat}, {@code exp}. Thiếu một claim là token không hợp lệ (401).
 *
 * <p>Claim bắt buộc được kiểm trên claim thô bằng {@code JWTClaimsSetVerifier} của Nimbus. Không kiểm bằng
 * {@code JwtClaimValidator} của Spring vì khi thiếu {@code iat}, Spring tự điền {@code exp - 1s} nên
 * claim trông như có mặt.
 */
@Configuration(proxyBeanMethods = false)
public class JwtDecoderConfig {

    private static final Set<String> REQUIRED_CLAIMS = Set.of("sub", "jti", "iat", "exp");

    @Bean
    ReactiveJwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.public-key-location}") Resource publicKeyLocation) {
        return NimbusReactiveJwtDecoder.withPublicKey(readPublicKey(publicKeyLocation))
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .jwtProcessorCustomizer(processor -> processor.setJWTClaimsSetVerifier(
                        new DefaultJWTClaimsVerifier<SecurityContext>(null, REQUIRED_CLAIMS)))
                .build();
    }

    private static RSAPublicKey readPublicKey(Resource location) {
        try (InputStream in = location.getInputStream()) {
            return RsaKeyConverters.x509().convert(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được khóa công khai JWT", e);
        }
    }
}

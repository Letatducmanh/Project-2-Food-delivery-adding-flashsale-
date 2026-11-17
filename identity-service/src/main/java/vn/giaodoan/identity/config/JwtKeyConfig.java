package vn.giaodoan.identity.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Khóa ký JWT RS256 (research.md D2). Khóa bí mật PKCS#8 (PEM) đọc từ {@code app.security.jwt-private-key-location};
 * khóa công khai suy ra từ khóa bí mật dạng CRT. Thiếu hoặc hỏng khóa thì service không khởi động.
 */
@Configuration
public class JwtKeyConfig {

    @Bean
    public RSAKey jwtSigningKey(SecurityProperties properties) {
        RSAPrivateKey privateKey;
        try (InputStream in = properties.jwtPrivateKeyLocation().getInputStream()) {
            privateKey = RsaKeyConverters.pkcs8().convert(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được khóa bí mật JWT (app.security.jwt-private-key-location)", e);
        }
        if (!(privateKey instanceof RSAPrivateCrtKey crtKey)) {
            throw new IllegalStateException("Khóa bí mật JWT phải là RSA dạng CRT để suy ra khóa công khai");
        }
        try {
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent()));
            return new RSAKey.Builder(publicKey).privateKey(privateKey).build();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Không suy ra được khóa công khai từ khóa bí mật JWT", e);
        }
    }

    @Bean
    public JwtEncoder jwtEncoder(RSAKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwtSigningKey)));
    }
}

package vn.giaodoan.gateway.support;

import java.security.interfaces.RSAPrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Tạo JWT mẫu theo contracts/auth-token.md: {@code sub}, {@code roles}, {@code jti}, {@code iat}, {@code exp}.
 * Mặc định ký RS256 bằng khóa của {@link TestKeyPair}, sống 15 phút. Có tùy chọn tạo token sai.
 */
public final class TestTokenFactory {

    private TestTokenFactory() {
    }

    /** Token hợp lệ cho người dùng {@code subject} với các vai trò cho trước. */
    public static String valid(String subject, String... roles) {
        return token().subject(subject).roles(roles).build();
    }

    /** Chuỗi không phải JWT. */
    public static String malformed() {
        return "khong.phai.jwt";
    }

    public static Builder token() {
        return new Builder();
    }

    public static final class Builder {

        private String subject = "1";
        private List<String> roles = List.of("CUSTOMER");
        private String jti = UUID.randomUUID().toString();
        private Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        private Instant expiresAt = issuedAt.plus(Duration.ofMinutes(15));
        private boolean omitSubject;
        private boolean omitJti;
        private boolean omitIssuedAt;
        private JWSAlgorithm algorithm = JWSAlgorithm.RS256;
        private RSAPrivateKey signingKey = TestKeyPair.privateKey();

        private Builder() {
        }

        public Builder subject(String subject) {
            this.subject = subject;
            return this;
        }

        public Builder roles(String... roles) {
            this.roles = List.of(roles);
            return this;
        }

        public Builder jti(String jti) {
            this.jti = jti;
            return this;
        }

        public Builder issuedAt(Instant issuedAt) {
            this.issuedAt = issuedAt.truncatedTo(ChronoUnit.SECONDS);
            return this;
        }

        public Builder expiresAt(Instant expiresAt) {
            this.expiresAt = expiresAt.truncatedTo(ChronoUnit.SECONDS);
            return this;
        }

        /** Token đã hết hạn từ một phút trước (cấp từ 16 phút trước). */
        public Builder expired() {
            this.issuedAt = Instant.now().minus(Duration.ofMinutes(16)).truncatedTo(ChronoUnit.SECONDS);
            this.expiresAt = Instant.now().minus(Duration.ofMinutes(1)).truncatedTo(ChronoUnit.SECONDS);
            return this;
        }

        public Builder withoutSubject() {
            this.omitSubject = true;
            return this;
        }

        public Builder withoutJti() {
            this.omitJti = true;
            return this;
        }

        public Builder withoutIssuedAt() {
            this.omitIssuedAt = true;
            return this;
        }

        /** Ký bằng thuật toán khác RS256 (cùng khóa RSA), ví dụ {@code JWSAlgorithm.RS512}. */
        public Builder algorithm(JWSAlgorithm algorithm) {
            this.algorithm = algorithm;
            return this;
        }

        /** Ký bằng một khóa riêng khác, nên chữ ký không khớp khóa công khai của gateway. */
        public Builder signedWithOtherKey() {
            this.signingKey = TestKeyPair.otherPrivateKey();
            return this;
        }

        public String build() {
            JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                    .claim("roles", roles)
                    .expirationTime(Date.from(expiresAt));
            if (!omitSubject) {
                claims.subject(subject);
            }
            if (!omitJti) {
                claims.jwtID(jti);
            }
            if (!omitIssuedAt) {
                claims.issueTime(Date.from(issuedAt));
            }
            try {
                SignedJWT jwt = new SignedJWT(new JWSHeader(algorithm), claims.build());
                jwt.sign(new RSASSASigner(signingKey));
                return jwt.serialize();
            } catch (JOSEException e) {
                throw new IllegalStateException("Không ký được token mẫu", e);
            }
        }
    }
}

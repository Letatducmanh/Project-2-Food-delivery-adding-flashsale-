package vn.giaodoan.gateway.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

/**
 * Cặp khóa RSA 2048 sinh tạm trong bộ nhớ lúc chạy test (D2 trong research.md).
 * Không có tệp khóa nào trong Git: khóa công khai chỉ được ghi ra một tệp PEM tạm,
 * xóa khi JVM thoát, để gateway đọc qua {@code public-key-location}.
 */
public final class TestKeyPair {

    private static final KeyPair PRIMARY = generate();
    private static final KeyPair OTHER = generate();
    private static volatile Path publicKeyFile;

    private TestKeyPair() {
    }

    public static RSAPublicKey publicKey() {
        return (RSAPublicKey) PRIMARY.getPublic();
    }

    public static RSAPrivateKey privateKey() {
        return (RSAPrivateKey) PRIMARY.getPrivate();
    }

    /** Khóa riêng của một cặp khác, dùng để ký token sai chữ ký. */
    public static RSAPrivateKey otherPrivateKey() {
        return (RSAPrivateKey) OTHER.getPrivate();
    }

    /** Đường dẫn tệp PEM khóa công khai (định dạng X.509 SubjectPublicKeyInfo). */
    public static synchronized Path publicKeyPemFile() {
        if (publicKeyFile == null) {
            try {
                Path file = Files.createTempFile("test-jwt-public-", ".pem");
                Files.writeString(file, toPem(PRIMARY.getPublic().getEncoded()), StandardCharsets.US_ASCII);
                file.toFile().deleteOnExit();
                publicKeyFile = file;
            } catch (IOException e) {
                throw new UncheckedIOException("Không ghi được khóa công khai tạm", e);
            }
        }
        return publicKeyFile;
    }

    /** Giá trị cho thuộc tính {@code spring.security.oauth2.resourceserver.jwt.public-key-location}. */
    public static String publicKeyLocation() {
        return publicKeyPemFile().toUri().toString();
    }

    private static String toPem(byte[] encoded) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(encoded);
        return "-----BEGIN PUBLIC KEY-----\n" + body + "\n-----END PUBLIC KEY-----\n";
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM không hỗ trợ RSA", e);
        }
    }
}

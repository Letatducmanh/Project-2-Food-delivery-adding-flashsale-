package vn.giaodoan.identity.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Component;

/**
 * Sinh và băm token làm mới (research.md D3). Token gốc là 32 byte từ {@link SecureRandom}, mã hóa Base64URL không
 * đệm (43 ký tự); chỉ bản băm SHA-256 dạng hex thường 64 ký tự (khớp {@code CHAR(64)}) được lưu. Token gốc chỉ nằm
 * trong phản hồi đăng nhập một lần, không bao giờ vào DB, log hay sự kiện.
 */
@Component
public class RefreshTokenGenerator {

    private static final int TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();

    public String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM thiếu SHA-256", e);
        }
    }
}

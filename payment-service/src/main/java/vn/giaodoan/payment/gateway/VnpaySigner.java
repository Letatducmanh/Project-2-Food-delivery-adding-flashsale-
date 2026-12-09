package vn.giaodoan.payment.gateway;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Ký và kiểm chữ ký VNPay 2.1.0 bằng HMAC-SHA512 (research.md D148). Lớp thuần: không biết Spring, không biết Mock hay
 * VNPay; mọi hàm nhận khóa như tham số nên test dùng khóa ngẫu nhiên.
 *
 * <ul>
 *   <li><b>Họ chuỗi truy vấn</b> (tạo liên kết thanh toán, kiểm IPN): bỏ {@code vnp_SecureHash} và
 *       {@code vnp_SecureHashType}, bỏ giá trị {@code null} hoặc rỗng, sắp tăng dần theo mã ký tự của tên, mã hóa tên và giá
 *       trị bằng {@code URLEncoder} (US-ASCII, khoảng trắng thành {@code +}), nối {@code tên=giá trị} bằng {@code &}.</li>
 *   <li><b>Họ chuỗi nối {@code |}</b> (API hoàn tiền và truy vấn): giá trị theo đúng thứ tự trường, {@code null} thành
 *       rỗng, nối bằng {@code |}, không mã hóa URL (D145 U2: suy ra từ tài liệu, chờ kiểm tay ở T126).</li>
 * </ul>
 *
 * <p>Chữ ký là hex <b>chữ thường</b>. Kiểm chữ ký không phân biệt hoa thường, so sánh bằng
 * {@link MessageDigest#isEqual} (thời gian không đổi); thiếu, rỗng, sai độ dài hay không phải hex đều coi là sai.
 */
public final class VnpaySigner {

    public static final String SECURE_HASH = "vnp_SecureHash";
    public static final String SECURE_HASH_TYPE = "vnp_SecureHashType";

    private static final String ALGORITHM = "HmacSHA512";
    private static final int HEX_LENGTH = 128;

    private VnpaySigner() {
    }

    // ------------------------------------------------------------------ họ chuỗi truy vấn

    /** Chuỗi truy vấn đã sắp và mã hóa, cũng là chuỗi đem ký. Không chứa khóa. */
    public static String queryString(Map<String, String> params) {
        List<String> names = new ArrayList<>(params.keySet());
        Collections.sort(names);
        StringBuilder query = new StringBuilder();
        for (String name : names) {
            String value = params.get(name);
            if (SECURE_HASH.equals(name) || SECURE_HASH_TYPE.equals(name) || value == null || value.isEmpty()) {
                continue;
            }
            if (query.length() > 0) {
                query.append('&');
            }
            query.append(URLEncoder.encode(name, StandardCharsets.US_ASCII)).append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.US_ASCII));
        }
        return query.toString();
    }

    /** Chữ ký (hex chữ thường) của chuỗi truy vấn. */
    public static String sign(Map<String, String> params, String secret) {
        return hmacHex(queryString(params), secret);
    }

    /** Chuỗi truy vấn kèm {@code vnp_SecureHash} ở cuối. */
    public static String signedQuery(Map<String, String> params, String secret) {
        String query = queryString(params);
        String hash = SECURE_HASH + "=" + hmacHex(query, secret);
        return query.isEmpty() ? hash : query + "&" + hash;
    }

    /** {@code baseUrl?chuỗi truy vấn&vnp_SecureHash=chữ ký}. */
    public static String signedUrl(String baseUrl, Map<String, String> params, String secret) {
        return baseUrl + "?" + signedQuery(params, secret);
    }

    /** Đúng khi {@code params} có {@code vnp_SecureHash} khớp chữ ký tính lại từ các tham số còn lại. */
    public static boolean verify(Map<String, String> params, String secret) {
        if (secret == null || secret.isBlank()) {
            return false;
        }
        return matches(params.get(SECURE_HASH), hmacHex(queryString(params), secret));
    }

    // ------------------------------------------------------------------ họ chuỗi nối '|'

    /** Các giá trị theo thứ tự trường, {@code null} thành rỗng, nối bằng {@code |}. */
    public static String pipeString(List<String> values) {
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                joined.append('|');
            }
            String value = values.get(i);
            if (value != null) {
                joined.append(value);
            }
        }
        return joined.toString();
    }

    /** Chữ ký (hex chữ thường) của chuỗi nối {@code |}. */
    public static String signPipe(List<String> values, String secret) {
        return hmacHex(pipeString(values), secret);
    }

    /** Kiểm chữ ký của phản hồi API theo chuỗi nối {@code |}. */
    public static boolean verifyPipe(List<String> values, String signature, String secret) {
        if (secret == null || secret.isBlank()) {
            return false;
        }
        return matches(signature, hmacHex(pipeString(values), secret));
    }

    // ------------------------------------------------------------------ chi tiết

    private static boolean matches(String received, String expected) {
        if (received == null || received.length() != HEX_LENGTH) {
            return false;
        }
        byte[] receivedBytes = received.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        for (byte b : receivedBytes) {
            boolean digit = (b >= '0' && b <= '9') || (b >= 'a' && b <= 'f');
            if (!digit) {
                return false;
            }
        }
        return MessageDigest.isEqual(receivedBytes, expected.getBytes(StandardCharsets.US_ASCII));
    }

    private static String hmacHex(String data, String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("Khóa ký không được rỗng");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            // Không đưa khóa hay dữ liệu vào thông báo
            throw new IllegalStateException("Không tính được HMAC-SHA512", e);
        }
    }
}

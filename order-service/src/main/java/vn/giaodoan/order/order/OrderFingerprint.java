package vn.giaodoan.order.order;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Vân tay của thân {@code POST /orders} (củng cố sau 011, việc 1): SHA-256, hex chữ thường 64 ký tự, tính từ
 * {@link PlaceOrderRequest} ĐÃ chuẩn hóa (khoảng trắng hai đầu đã bỏ, số điện thoại đã bỏ khoảng trắng và dấu chấm,
 * chỉ dẫn giao rỗng là {@code null}), nên khoảng trắng thừa không làm đổi vân tay. Không dùng khóa bí mật: vân tay chỉ để
 * so sánh nội bộ, không phải chữ ký.
 *
 * <p>Tám trường theo đúng thứ tự: {@code paymentMethod}, {@code expectedTotal}, {@code recipientName},
 * {@code recipientPhone}, {@code deliveryStreet}, {@code deliveryWard}, {@code deliveryProvince}, {@code deliveryNote}.
 * Mỗi trường được ghi dạng {@code <số byte UTF-8>:<giá trị>} ({@code -1:} cho {@code null}) để hai bộ trường khác nhau
 * không cho cùng một chuỗi đầu vào (ví dụ chuyển chữ giữa hai trường kề nhau).
 */
final class OrderFingerprint {

    private OrderFingerprint() {
    }

    static String of(PlaceOrderRequest request) {
        ByteArrayOutputStream canonical = new ByteArrayOutputStream();
        append(canonical, request.paymentMethod().name());
        append(canonical, Long.toString(request.expectedTotal()));
        append(canonical, request.recipientName());
        append(canonical, request.recipientPhone());
        append(canonical, request.deliveryStreet());
        append(canonical, request.deliveryWard());
        append(canonical, request.deliveryProvince());
        append(canonical, request.deliveryNote());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray()));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 luôn có trong JDK", ex);
        }
    }

    private static void append(ByteArrayOutputStream out, String value) {
        byte[] bytes = value == null ? null : value.getBytes(StandardCharsets.UTF_8);
        byte[] prefix = ((bytes == null ? -1 : bytes.length) + ":").getBytes(StandardCharsets.US_ASCII);
        out.writeBytes(prefix);
        if (bytes != null) {
            out.writeBytes(bytes);
        }
    }
}

package vn.giaodoan.payment.config;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code app.payment.*}: cổng thanh toán và liên kết thanh toán (tính năng 011, research.md D146). Mọi giá trị mặc định
 * nằm ở {@code application.yml}; bí mật ({@code tmn-code}, {@code hash-secret}) chỉ đến từ biến môi trường
 * {@code VNPAY_TMN_CODE}, {@code VNPAY_HASH_SECRET} và không bao giờ hiện trong {@link #toString()} hay thông báo lỗi.
 *
 * <p>Khi nào không khởi động: {@code provider=vnpay} mà thiếu {@code tmn-code} hoặc {@code hash-secret}. {@code provider=mock}
 * mà thiếu {@code hash-secret} vẫn khởi động (để 010 và đường COD không bị chặn), ghi {@code WARN}; yêu cầu cần khóa sẽ bị
 * từ chối từng lần.
 */
@ConfigurationProperties("app.payment")
public record PaymentProperties(Provider provider, @DefaultValue Vnpay vnpay, @DefaultValue Mock mock,
        @DefaultValue Link link) {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentProperties.class);

    /** Cổng thanh toán đang dùng: {@code mock} (mặc định) hoặc {@code vnpay}. */
    public enum Provider {
        MOCK, VNPAY
    }

    public PaymentProperties {
        if (provider == null) {
            throw new IllegalArgumentException("app.payment.provider phải là mock hoặc vnpay");
        }
        if (provider == Provider.VNPAY) {
            if (isBlank(vnpay.tmnCode())) {
                throw new IllegalArgumentException(
                        "app.payment.provider=vnpay nhưng thiếu app.payment.vnpay.tmn-code (biến môi trường VNPAY_TMN_CODE)");
            }
            if (isBlank(vnpay.hashSecret())) {
                throw new IllegalArgumentException(
                        "app.payment.provider=vnpay nhưng thiếu app.payment.vnpay.hash-secret (biến môi trường VNPAY_HASH_SECRET)");
            }
        } else if (isBlank(vnpay.hashSecret())) {
            LOG.warn("app.payment.vnpay.hash-secret chưa đặt (biến môi trường VNPAY_HASH_SECRET): "
                    + "lấy liên kết thanh toán sẽ trả 503 và IPN sẽ trả 97 cho tới khi đặt khóa");
        }
    }

    /** Có khóa ký (không rỗng) hay không. Mock và VNPay cùng dùng khóa này (FR-110). */
    public boolean hasHashSecret() {
        return !isBlank(vnpay.hashSecret());
    }

    /**
     * Kết nối VNPay. {@code tmnCode} và {@code hashSecret} là bí mật.
     *
     * @param serverIp {@code vnp_IpAddr} của API hoàn tiền và truy vấn: IP máy chủ gọi
     * @param orderType {@code vnp_OrderType} (D145 U8)
     */
    public record Vnpay(String tmnCode, String hashSecret, String payUrl, String apiUrl, String returnUrl,
            String serverIp, String orderType) {

        @Override
        public String toString() {
            return "Vnpay[tmnCode=" + mask(tmnCode) + ", hashSecret=" + mask(hashSecret) + ", payUrl=" + payUrl
                    + ", apiUrl=" + apiUrl + ", returnUrl=" + returnUrl + ", serverIp=" + serverIp + ", orderType="
                    + orderType + "]";
        }
    }

    /**
     * Cổng giả lập: dựng liên kết như VNPay nhưng trỏ tới {@code payUrl} không phân giải được; {@code refundMode} là
     * {@code accept} hoặc {@code fail}; {@code queryMode} (truy vấn trạng thái, đối soát) là {@code success}, {@code failed},
     * {@code notfound} hoặc {@code unknown} (mặc định).
     */
    public record Mock(String payUrl, String refundMode, String queryMode) {
    }

    /** {@code app.payment.link.retry-after}: gợi ý chờ khi bản ghi thanh toán chưa có (FR-123). */
    public record Link(Duration retryAfter) {
    }

    @Override
    public String toString() {
        return "PaymentProperties[provider=" + provider + ", vnpay=" + vnpay + ", mock=" + mock + ", link=" + link + "]";
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String mask(String secret) {
        return isBlank(secret) ? "(chưa đặt)" : "***";
    }
}

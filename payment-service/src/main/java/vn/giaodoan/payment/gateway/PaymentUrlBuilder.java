package vn.giaodoan.payment.gateway;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import vn.giaodoan.payment.config.PaymentProperties;

/**
 * Bộ dựng tham số liên kết thanh toán, dùng chung cho Mock và VNPay để hai bên chỉ khác địa chỉ gốc (research.md D147,
 * D149). Ngày giờ gửi cổng luôn ở GMT+7 ({@code Asia/Ho_Chi_Minh}) theo tài liệu, không đổi theo cấu hình.
 */
public final class PaymentUrlBuilder {

    private static final ZoneId VNPAY_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VNPAY_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(VNPAY_ZONE);

    private PaymentUrlBuilder() {
    }

    /** {@code yyyyMMddHHmmss} ở GMT+7. */
    public static String vnpDate(Instant instant) {
        return VNPAY_DATE.format(instant);
    }

    /** Đổi {@code yyyyMMddHHmmss} GMT+7 của cổng thành {@link Instant}; rỗng thì {@code null}, sai định dạng thì ném lỗi. */
    public static Instant parseVnpDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return java.time.LocalDateTime.parse(value.strip(), VNPAY_DATE).atZone(VNPAY_ZONE).toInstant();
        } catch (java.time.format.DateTimeParseException e) {
            throw new PaymentGatewayException("Ngày giờ của phản hồi sai định dạng");
        }
    }

    static String build(String baseUrl, String tmnCode, PaymentProperties.Vnpay config, String secret,
            PaymentUrlRequest request) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", tmnCode);
        params.put("vnp_Amount", Long.toString(Math.multiplyExact(request.amount(), 100L)));
        params.put("vnp_CreateDate", vnpDate(request.createdAt()));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_IpAddr", request.clientIp());
        params.put("vnp_Locale", "vn");
        params.put("vnp_OrderInfo", "Thanh toan don hang " + request.orderCode());
        params.put("vnp_OrderType", config.orderType());
        params.put("vnp_ReturnUrl", config.returnUrl());
        params.put("vnp_ExpireDate", vnpDate(request.expiresAt()));
        params.put("vnp_TxnRef", request.txnRef());
        return VnpaySigner.signedUrl(baseUrl, params, secret);
    }
}

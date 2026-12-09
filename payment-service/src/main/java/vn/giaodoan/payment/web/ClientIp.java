package vn.giaodoan.payment.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Địa chỉ khách cho {@code vnp_IpAddr} (research.md D149; cùng quy ước {@code ClientInfo} của identity-service): phần tử CUỐI
 * của {@code X-Forwarded-For} (Spring Cloud Gateway nối địa chỉ kết nối TCP vào cuối, giá trị khách tự gửi nằm trước), thiếu
 * thì {@code getRemoteAddr()}; {@code ::1} và {@code 0:0:0:0:0:0:0:1} đổi thành {@code 127.0.0.1}; dưới 7 ký tự (VNPay đòi
 * 7–45) thì dùng {@code 127.0.0.1}; cắt còn 45 ({@code client_ip VARCHAR(45)}). Không đổi Gateway; cắt mất giá trị tạo giả
 * nên không phải lỗ hổng ({@code vnp_IpAddr} chỉ phục vụ VNPay chống gian lận).
 */
public final class ClientIp {

    static final String LOOPBACK = "127.0.0.1";
    private static final String FORWARDED_FOR = "X-Forwarded-For";
    private static final int MIN_LENGTH = 7;
    private static final int MAX_LENGTH = 45;

    private ClientIp() {
    }

    public static String resolve(HttpServletRequest request) {
        String candidate = lastForwarded(request.getHeader(FORWARDED_FOR));
        if (candidate == null) {
            candidate = request.getRemoteAddr();
        }
        candidate = candidate == null ? "" : candidate.strip();
        if (candidate.equals("::1") || candidate.equals("0:0:0:0:0:0:0:1")) {
            return LOOPBACK;
        }
        if (candidate.length() < MIN_LENGTH) {
            return LOOPBACK;
        }
        return candidate.length() > MAX_LENGTH ? candidate.substring(0, MAX_LENGTH) : candidate;
    }

    /** Phần tử cuối không rỗng của danh sách, hoặc {@code null} nếu header thiếu hay rỗng. */
    private static String lastForwarded(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        String[] parts = header.split(",");
        String last = parts[parts.length - 1].strip();
        return last.isEmpty() ? null : last;
    }
}

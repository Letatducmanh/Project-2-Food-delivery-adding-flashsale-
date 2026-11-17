package vn.giaodoan.identity.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Dấu vết thiết bị của một phiên đăng nhập (research.md D8). Chỉ để kiểm tra, không dùng cho quyết định bảo mật.
 *
 * @param userAgent header {@code User-Agent}, tối đa 255 ký tự, thiếu thì {@code null}
 * @param ipAddress phần tử CUỐI của {@code X-Forwarded-For} (do Gateway nối vào, client không giả được), thiếu thì
 *                  {@code getRemoteAddr()}; tối đa 45 ký tự
 */
public record ClientInfo(String userAgent, String ipAddress) {

    static final int MAX_USER_AGENT = 255;
    static final int MAX_IP_ADDRESS = 45;

    public static ClientInfo from(HttpServletRequest request) {
        return new ClientInfo(
                truncate(request.getHeader("User-Agent"), MAX_USER_AGENT),
                truncate(lastForwardedFor(request), MAX_IP_ADDRESS));
    }

    private static String lastForwardedFor(HttpServletRequest request) {
        String header = request.getHeader("X-Forwarded-For");
        if (header != null) {
            String[] parts = header.split(",");
            String last = parts[parts.length - 1].trim();
            if (!last.isEmpty()) {
                return last;
            }
        }
        return request.getRemoteAddr();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}

package vn.giaodoan.flashsale.security;

import java.util.Arrays;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Danh tính người gọi do Gateway gắn qua {@code X-User-Id} và {@code X-User-Roles} (research.md D201, cùng cách với
 * order-service). Service không giải mã JWT, không nhận mã người dùng hay vai trò từ thân yêu cầu: chỉ hai header
 * này (Gateway luôn xóa header cùng tên do người gọi gửi rồi đặt lại từ token đã xác thực).
 */
public record CurrentUser(long userId, Set<String> roles) {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String USER_ROLES_HEADER = "X-User-Roles";

    private static final Pattern POSITIVE_INTEGER = Pattern.compile("[1-9][0-9]{0,18}");

    public CurrentUser {
        roles = Set.copyOf(roles);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    /**
     * Đọc danh tính từ header. Thiếu hoặc sai {@code X-User-Id} (không phải số nguyên dương) thì 401
     * {@code UNAUTHENTICATED}. {@code X-User-Roles} thiếu hoặc rỗng nghĩa là không có vai trò nào.
     */
    public static CurrentUser from(HttpServletRequest request) {
        String rawId = request.getHeader(USER_ID_HEADER);
        long userId = parseUserId(rawId == null ? "" : rawId.strip());
        String rawRoles = request.getHeader(USER_ROLES_HEADER);
        Set<String> roles = rawRoles == null ? Set.of() : Arrays.stream(rawRoles.split(","))
                .map(String::strip)
                .filter(role -> !role.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        return new CurrentUser(userId, roles);
    }

    private static long parseUserId(String value) {
        if (POSITIVE_INTEGER.matcher(value).matches()) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException ex) {
                // vượt phạm vi long: coi như sai định dạng
            }
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED, "Chưa xác thực");
    }
}

package vn.giaodoan.identity.outbox;

import java.util.UUID;

/**
 * Nội dung sự kiện {@code UserRegistered}. Không có số điện thoại, mật khẩu hay token.
 * notification-service tạo {@code user_contacts} từ {@code userId}, {@code email}, {@code fullName}.
 */
public record UserRegisteredPayload(UUID eventId, Long userId, String email, String fullName, String role) {
}

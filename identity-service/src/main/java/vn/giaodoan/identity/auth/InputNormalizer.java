package vn.giaodoan.identity.auth;

import java.util.Locale;

/**
 * Chuẩn hóa dữ liệu nhập trước khi kiểm tra (research.md D11), dùng chung cho đăng ký và đăng nhập.
 * Chỉ chuẩn hóa, không kiểm tra hợp lệ: giá trị lạ được giữ nguyên để bước kiểm tra từ chối.
 */
public final class InputNormalizer {

    private InputNormalizer() {
    }

    /** Cắt khoảng trắng hai đầu và đổi sang chữ thường ({@code Locale.ROOT}). */
    public static String email(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    /** Bỏ khoảng trắng và dấu chấm; mọi ký tự khác (dấu {@code -}, {@code +}, chữ) giữ nguyên. */
    public static String phone(String value) {
        return value == null ? null : value.replaceAll("[\\s.]", "");
    }

    /** Cắt khoảng trắng hai đầu. */
    public static String fullName(String value) {
        return value == null ? null : value.strip();
    }
}

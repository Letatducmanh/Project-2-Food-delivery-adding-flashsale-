package vn.giaodoan.identity.auth;

import java.util.regex.Pattern;

/**
 * Quy tắc mật khẩu khi đăng ký (FR-007): 8–64 ký tự ASCII in được ({@code 0x21}–{@code 0x7E}, không dấu cách,
 * không chữ có dấu), có ít nhất một chữ cái a–z/A–Z và một chữ số. Giới hạn 64 ký tự nằm dưới giới hạn 72 byte
 * của BCrypt, và vì chỉ gồm ASCII nên mỗi ký tự đúng một byte: không có chuyện phần cuối bị BCrypt âm thầm cắt bỏ.
 * Đăng nhập KHÔNG áp quy tắc này (research.md D7).
 */
public final class PasswordRules {

    public static final String MESSAGE = "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu "
            + "(không dấu cách), có ít nhất một chữ cái và một chữ số";

    private static final Pattern PATTERN = Pattern.compile("(?=.*[A-Za-z])(?=.*\\d)[\\x21-\\x7E]{8,64}");

    private PasswordRules() {
    }

    public static boolean isValid(String password) {
        return password != null && PATTERN.matcher(password).matches();
    }
}

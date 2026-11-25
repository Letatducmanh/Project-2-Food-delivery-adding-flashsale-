package vn.giaodoan.restaurant.restaurant;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Chuẩn hóa dữ liệu nhập trước khi kiểm hợp lệ và lưu. Lớp thuần, không phụ thuộc Spring.
 *
 * <ul>
 *   <li>Điện thoại: bỏ khoảng trắng và dấu {@code .}, rồi phải đúng {@code 0} cộng 9 chữ số ASCII (10 số). Đầu số
 *       quốc tế {@code +84}, dấu gạch, ngoặc không nhận.</li>
 *   <li>Chuỗi chữ ({@code name}, {@code street}, {@code ward}, {@code province}): bỏ khoảng trắng hai đầu.</li>
 *   <li>Lý do: bỏ khoảng trắng hai đầu; rỗng hoặc dài hơn {@link #REASON_MAX_LENGTH} ký tự là không hợp lệ.</li>
 * </ul>
 */
public final class InputNormalizer {

    /** Độ dài tối đa của lý do (cột {@code review_note} của V1 là {@code VARCHAR(500)}). */
    public static final int REASON_MAX_LENGTH = 500;

    private static final Pattern PHONE = Pattern.compile("0[0-9]{9}");

    private InputNormalizer() {
    }

    /** Số điện thoại đã chuẩn hóa ({@code 0901234567}); rỗng nếu không hợp lệ. */
    public static Optional<String> phone(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        StringBuilder digits = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (!Character.isWhitespace(c) && c != '.') {
                digits.append(c);
            }
        }
        String phone = digits.toString();
        return PHONE.matcher(phone).matches() ? Optional.of(phone) : Optional.empty();
    }

    /** Chuỗi bỏ khoảng trắng hai đầu; {@code null} thành chuỗi rỗng. */
    public static String text(String raw) {
        return raw == null ? "" : raw.strip();
    }

    /** Lý do đã bỏ khoảng trắng hai đầu; rỗng nếu trống hoặc dài hơn 500 ký tự. */
    public static Optional<String> reason(String raw) {
        String reason = text(raw);
        if (reason.isEmpty() || reason.length() > REASON_MAX_LENGTH) {
            return Optional.empty();
        }
        return Optional.of(reason);
    }
}

package vn.giaodoan.restaurant.restaurant;

import java.text.Normalizer;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Pattern;

/**
 * Chuẩn hóa dữ liệu nhập trước khi kiểm hợp lệ và lưu. Lớp thuần, không phụ thuộc Spring.
 *
 * <ul>
 *   <li>Điện thoại: bỏ khoảng trắng và dấu {@code .}, rồi phải đúng {@code 0} cộng 9 chữ số ASCII (10 số). Đầu số
 *       quốc tế {@code +84}, dấu gạch, ngoặc không nhận.</li>
 *   <li>Chuỗi chữ ({@code name}, {@code street}, {@code ward}, {@code province}): bỏ khoảng trắng hai đầu.</li>
 *   <li>Lý do: bỏ khoảng trắng hai đầu; rỗng hoặc dài hơn {@link #REASON_MAX_LENGTH} ký tự là không hợp lệ.</li>
 *   <li>Thực đơn (tính năng 005, research.md D31): tên danh mục = bỏ khoảng trắng hai đầu rồi chuẩn hóa NFC, 1 đến
 *       {@link #CATEGORY_NAME_MAX_LENGTH} ký tự; tên món bỏ khoảng trắng hai đầu, 1 đến
 *       {@link #DISH_NAME_MAX_LENGTH}; mô tả bỏ khoảng trắng hai đầu, rỗng thì {@code null}, tối đa
 *       {@link #DESCRIPTION_MAX_LENGTH}; giá là số nguyên đồng trong {@code [MIN_PRICE, MAX_PRICE]}. Độ dài đếm theo
 *       ký tự Unicode (code point) như {@code VARCHAR(n)} của PostgreSQL.</li>
 * </ul>
 */
public final class InputNormalizer {

    /** Độ dài tối đa của lý do (cột {@code review_note} của V1 là {@code VARCHAR(500)}). */
    public static final int REASON_MAX_LENGTH = 500;

    /** Tên danh mục dài tối đa 100 ký tự ({@code menu_categories.name VARCHAR(100)}). */
    public static final int CATEGORY_NAME_MAX_LENGTH = 100;
    /** Tên món dài tối đa 150 ký tự ({@code dishes.name VARCHAR(150) NOT NULL}). */
    public static final int DISH_NAME_MAX_LENGTH = 150;
    /** Mô tả món dài tối đa 1000 ký tự ({@code dishes.description VARCHAR(1000)}). */
    public static final int DESCRIPTION_MAX_LENGTH = 1000;
    /** Giá món nhỏ nhất, đồng ({@code ck_dishes_price CHECK (price > 0)}). */
    public static final long MIN_PRICE = 1;
    /** Giá món lớn nhất, đồng (spec C8; trần chỉ ở mã, không ở cơ sở dữ liệu). */
    public static final long MAX_PRICE = 10_000_000;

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

    /** Tên danh mục: bỏ khoảng trắng hai đầu rồi chuẩn hóa NFC; rỗng nếu trống hoặc dài hơn 100 ký tự. */
    public static Optional<String> categoryName(String raw) {
        String name = Normalizer.normalize(text(raw), Normalizer.Form.NFC);
        return withinLength(name, CATEGORY_NAME_MAX_LENGTH) ? Optional.of(name) : Optional.empty();
    }

    /** Tên món: bỏ khoảng trắng hai đầu; rỗng nếu trống hoặc dài hơn 150 ký tự. */
    public static Optional<String> dishName(String raw) {
        String name = text(raw);
        return withinLength(name, DISH_NAME_MAX_LENGTH) ? Optional.of(name) : Optional.empty();
    }

    /** Mô tả món: bỏ khoảng trắng hai đầu; trống thì {@code null} (không có mô tả). Độ dài kiểm bằng {@link #descriptionTooLong}. */
    public static String dishDescription(String raw) {
        String description = text(raw);
        return description.isEmpty() ? null : description;
    }

    /** {@code true} khi mô tả (đã chuẩn hóa, có thể {@code null}) dài hơn 1000 ký tự. */
    public static boolean descriptionTooLong(String normalised) {
        return normalised != null && normalised.codePointCount(0, normalised.length()) > DESCRIPTION_MAX_LENGTH;
    }

    /**
     * Giá đồng từ chuỗi: chỉ chữ số ASCII (không dấu, không khoảng trắng, không phần thập phân), trong
     * {@code [MIN_PRICE, MAX_PRICE]}; rỗng nếu sai (kể cả số vượt 64 bit).
     */
    public static OptionalLong parsePrice(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > 18 || !raw.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return OptionalLong.empty();
        }
        long price = Long.parseLong(raw);
        return price >= MIN_PRICE && price <= MAX_PRICE ? OptionalLong.of(price) : OptionalLong.empty();
    }

    private static boolean withinLength(String value, int max) {
        int length = value.codePointCount(0, value.length());
        return length >= 1 && length <= max;
    }
}

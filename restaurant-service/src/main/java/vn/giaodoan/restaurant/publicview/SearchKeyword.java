package vn.giaodoan.restaurant.publicview;

import java.text.Normalizer;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Chuẩn hóa từ khóa tìm kiếm (specs/006-khach-xem-quan/research.md D50). Phía Java chỉ làm phần không phụ thuộc bảng quy
 * tắc {@code unaccent}: bỏ U+0000 (PostgreSQL không nhận ký tự này trong chuỗi), NFC, gộp khoảng trắng, cắt hai đầu,
 * đếm code point. Khóa so sánh do <b>database</b> tính bằng {@code fn_search_text}, giống hệt trigger điền
 * {@code search_text}; ký tự {@code LIKE} chỉ được thoát <b>sau</b> bước đó, vì {@code unaccent} đổi {@code ％}
 * (toàn chiều rộng) thành {@code %}.
 */
final class SearchKeyword {

    static final int MIN_LENGTH = 2;
    static final int MAX_LENGTH = 150;

    private static final Pattern WHITE_SPACE = Pattern.compile("\\p{IsWhite_Space}+");

    private SearchKeyword() {
    }

    /** Mẫu so khớp: khóa đã chuẩn hóa, và hai mẫu {@code LIKE} đã thoát ({@code %khóa%} và {@code khóa%}). */
    record MatchPattern(String key, String like, String prefix) {
    }

    /** Từ khóa đã chuẩn hóa phía Java; chuỗi rỗng nghĩa là vắng. */
    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String withoutNul = raw.replace("\0", "");
        String composed = Normalizer.normalize(withoutNul, Normalizer.Form.NFC);
        return WHITE_SPACE.matcher(composed).replaceAll(" ").trim();
    }

    /** Đủ từ {@value #MIN_LENGTH} đến {@value #MAX_LENGTH} code point (đếm trên từ khóa đã chuẩn hóa). */
    static boolean hasValidLength(String normalized) {
        int length = normalized.codePointCount(0, normalized.length());
        return length >= MIN_LENGTH && length <= MAX_LENGTH;
    }

    /** Thoát {@code \}, {@code %}, {@code _} để {@code LIKE} coi chúng là chữ. */
    static String escapeLike(String key) {
        StringBuilder escaped = new StringBuilder(key.length() + 4);
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c == '\\' || c == '%' || c == '_') {
                escaped.append('\\');
            }
            escaped.append(c);
        }
        return escaped.toString();
    }

    /**
     * Mẫu so khớp của một từ khóa đã chuẩn hóa và hợp lệ.
     *
     * @param searchText hàm bỏ dấu của database ({@code fn_search_text}), nhận từ khóa <b>chưa</b> thoát
     * @return rỗng khi khóa rỗng hoặc toàn khoảng trắng sau bước đó: mẫu {@code %%} sẽ khớp tất cả, nên người gọi trả
     *         trang rỗng và không chạy truy vấn nào nữa
     */
    static Optional<MatchPattern> pattern(String normalized, UnaryOperator<String> searchText) {
        String key = searchText.apply(normalized);
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        String escaped = escapeLike(key);
        return Optional.of(new MatchPattern(key, "%" + escaped + "%", escaped + "%"));
    }
}

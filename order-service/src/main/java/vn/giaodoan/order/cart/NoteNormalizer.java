package vn.giaodoan.order.cart;

import java.text.Normalizer;

/**
 * Chuẩn hóa ghi chú của dòng giỏ (research.md D92): bỏ khoảng trắng hai đầu, chuẩn hóa NFC, rỗng = không có ghi chú,
 * tối đa {@value #MAX_CODE_POINTS} code point, không chứa ký tự điều khiển. Hai ghi chú chỉ khác nhau ở khoảng trắng hai
 * đầu hoặc dạng Unicode (tổ hợp, dựng sẵn) là một.
 */
public final class NoteNormalizer {

    public static final int MAX_CODE_POINTS = 200;

    public static final String TOO_LONG_MESSAGE = "Ghi chú tối đa 200 ký tự";
    public static final String CONTROL_CHAR_MESSAGE = "Ghi chú không được chứa ký tự điều khiển";

    private NoteNormalizer() {
    }

    /**
     * Ghi chú đã chuẩn hóa, hoặc {@code null} khi không có ghi chú.
     *
     * @throws IllegalArgumentException ghi chú quá dài hoặc chứa ký tự điều khiển; thông điệp là câu báo lỗi cho người
     *         dùng
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String note = Normalizer.normalize(raw.strip(), Normalizer.Form.NFC);
        if (note.isEmpty()) {
            return null;
        }
        if (note.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(CONTROL_CHAR_MESSAGE);
        }
        if (note.codePointCount(0, note.length()) > MAX_CODE_POINTS) {
            throw new IllegalArgumentException(TOO_LONG_MESSAGE);
        }
        return note;
    }
}

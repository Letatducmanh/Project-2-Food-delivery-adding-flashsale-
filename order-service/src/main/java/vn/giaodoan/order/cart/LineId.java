package vn.giaodoan.order.cart;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

/**
 * Mã dòng giỏ (research.md D92): Base64URL không đệm của chuỗi UTF-8 {@code {dishId}|{ghi chú}}, đúng bằng tên trường
 * của dòng trong HASH {@code cart:{customerId}}. Giao diện coi là chuỗi mờ. Ghi chú có thể chứa {@code |}: chuỗi được
 * tách tại dấu {@code |} đầu tiên.
 */
public final class LineId {

    private static final char SEPARATOR = '|';

    /** Món và ghi chú (đã chuẩn hóa, {@code null} = không có) của một dòng. */
    public record Key(long dishId, String note) {
    }

    private LineId() {
    }

    /** Tên trường của dòng trong HASH giỏ. */
    public static String field(long dishId, String note) {
        return dishId + "|" + (note == null ? "" : note);
    }

    public static String encode(long dishId, String note) {
        return encodeField(field(dishId, note));
    }

    static String encodeField(String field) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(field.getBytes(StandardCharsets.UTF_8));
    }

    /** Dòng mà {@code lineId} trỏ tới; rỗng khi không giải mã được hoặc không đúng dạng {@code {dishId}|...}. */
    public static Optional<Key> decode(String lineId) {
        if (lineId == null || lineId.isEmpty() || lineId.indexOf('=') >= 0) {
            return Optional.empty();
        }
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(lineId);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        String field;
        try {
            field = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException ex) {
            return Optional.empty();
        }
        return fromField(field);
    }

    /** Dòng ứng với tên trường trong HASH; rỗng khi không đúng dạng (ví dụ trường {@code restaurant}). */
    public static Optional<Key> fromField(String field) {
        int sep = field.indexOf(SEPARATOR);
        if (sep <= 0) {
            return Optional.empty();
        }
        String idPart = field.substring(0, sep);
        if (!idPart.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return Optional.empty();
        }
        long dishId;
        try {
            dishId = Long.parseLong(idPart);
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
        if (dishId <= 0) {
            return Optional.empty();
        }
        String note = field.substring(sep + 1);
        return Optional.of(new Key(dishId, note.isEmpty() ? null : note));
    }
}

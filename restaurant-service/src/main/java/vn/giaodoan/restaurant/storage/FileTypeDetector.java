package vn.giaodoan.restaurant.storage;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * Nhận diện loại tệp bằng dấu hiệu đầu tệp (research.md D1, FR-010): PDF bắt đầu bằng {@code %PDF-} ở offset 0, JPEG
 * bằng {@code FF D8 FF}, PNG bằng 8 byte {@code 89 50 4E 47 0D 0A 1A 0A}. Chỉ đọc tối đa {@link #HEAD_BYTES} byte đầu,
 * không đọc cả tệp, không dùng thư viện ngoài. Rác trước dấu hiệu bị từ chối (nghiêm ngặt).
 *
 * <p>Khai báo {@code Content-Type} của người gửi không bao giờ làm một nội dung không nhận diện được thành hợp lệ;
 * khai báo chỉ được so để TỪ CHỐI khi mâu thuẫn với nội dung thật. Tên tệp không phải đầu vào của lớp này.
 */
@Component
public class FileTypeDetector {

    /** Số byte đầu tối đa cần đọc (độ dài chữ ký PNG). */
    public static final int HEAD_BYTES = 8;

    private static final String OCTET_STREAM = "application/octet-stream";

    private static final byte[] PDF_SIGNATURE = { '%', 'P', 'D', 'F', '-' };
    private static final byte[] JPEG_SIGNATURE = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
    private static final byte[] PNG_SIGNATURE = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };

    /** Loại theo các byte đầu tệp; rỗng nếu không khớp (tệp rỗng, ngắn hơn chữ ký, chữ thuần, rác trước chữ ký). */
    public Optional<DetectedType> detect(byte[] head) {
        if (head == null) {
            return Optional.empty();
        }
        if (startsWith(head, PDF_SIGNATURE)) {
            return Optional.of(DetectedType.PDF);
        }
        if (startsWith(head, JPEG_SIGNATURE)) {
            return Optional.of(DetectedType.JPEG);
        }
        if (startsWith(head, PNG_SIGNATURE)) {
            return Optional.of(DetectedType.PNG);
        }
        return Optional.empty();
    }

    /**
     * Như {@link #detect(byte[])} nhưng so thêm loại khai báo: khai báo không rỗng mà khác loại nội dung thật thì kết quả
     * rỗng (từ chối). Khai báo rỗng, {@code null} hoặc {@code application/octet-stream} (loại chung chung của client
     * không biết loại tệp) coi như không khai báo, bị bỏ qua. Mọi khai báo khác (kể cả {@code image/jpg}) phải đúng
     * bằng loại nội dung thật. So không phân biệt hoa thường và bỏ phần tham số sau dấu {@code ;}.
     */
    public Optional<DetectedType> detect(byte[] head, String declaredContentType) {
        return detect(head).filter(type -> matchesDeclared(type, declaredContentType));
    }

    /** Đọc tối đa {@link #HEAD_BYTES} byte đầu của luồng (không đọc tiếp, không đóng luồng) rồi nhận diện. */
    public Optional<DetectedType> detect(InputStream stream) throws IOException {
        return detect(stream.readNBytes(HEAD_BYTES));
    }

    /** Như {@link #detect(InputStream)} kèm so khai báo như {@link #detect(byte[], String)}. */
    public Optional<DetectedType> detect(InputStream stream, String declaredContentType) throws IOException {
        return detect(stream.readNBytes(HEAD_BYTES), declaredContentType);
    }

    private static boolean matchesDeclared(DetectedType type, String declared) {
        if (declared == null || declared.isBlank()) {
            return true;
        }
        String normalised = declared;
        int semicolon = normalised.indexOf(';');
        if (semicolon >= 0) {
            normalised = normalised.substring(0, semicolon);
        }
        normalised = normalised.strip().toLowerCase(Locale.ROOT);
        if (normalised.isEmpty() || OCTET_STREAM.equals(normalised)) {
            return true;
        }
        return type.contentType().equals(normalised);
    }

    private static boolean startsWith(byte[] data, byte[] signature) {
        if (data.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (data[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }
}

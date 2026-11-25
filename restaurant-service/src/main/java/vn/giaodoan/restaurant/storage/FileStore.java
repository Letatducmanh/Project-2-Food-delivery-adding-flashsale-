package vn.giaodoan.restaurant.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Lớp cơ sở của kho tệp trên đĩa (research.md D1, D2 của 004; D25 của 005): kho giấy tờ ({@link DocumentStorage}) và kho
 * ảnh món ({@code DishImageStorage}) dùng chung cách ghi, đọc, xóa. Tên lưu do hệ thống sinh:
 * {@code <UUID>.<đuôi theo loại nội dung>}; tên hay đuôi người dùng đặt không bao giờ tham gia. Ghi theo luồng vào
 * {@code <UUID>.part} cùng thư mục rồi đổi tên nguyên tử ({@code ATOMIC_MOVE}) nên không bao giờ có tệp cuối ghi dở.
 *
 * <p>Mọi lỗi hệ thống tệp (ghi, đọc, di chuyển) thành {@link ApiException} 500 {@code INTERNAL_ERROR} với thông điệp
 * chung, KHÔNG mang nguyên nhân hay thông điệp gốc, vì thông điệp của {@code NoSuchFileException} hay
 * {@code AccessDeniedException} chính là đường dẫn tuyệt đối. Log chỉ ghi tên lớp ngoại lệ, không ghi đường dẫn,
 * khóa, thông điệp, stack trace hay nội dung tệp. Logger là logger của lớp con cụ thể ({@code getClass()}).
 */
public abstract class FileStore {

    /** Tên gốc dài tối đa 255 ký tự khớp cột {@code restaurant_documents.file_name}. */
    static final int MAX_NAME_LENGTH = 255;

    private static final String FALLBACK_NAME = "tep-giay-to";
    private static final int BUFFER_SIZE = 8192;

    private final Logger log = LoggerFactory.getLogger(getClass());

    private final Path root;
    private final long maxFileBytes;
    private final String kind;

    /**
     * @param root         thư mục gốc của kho
     * @param maxFileBytes dung lượng tối đa mỗi tệp, tính bằng byte
     * @param kind         tên loại tệp dùng trong log ({@code giấy tờ}, {@code ảnh món}); không chứa dữ liệu người dùng
     */
    protected FileStore(Path root, long maxFileBytes, String kind) {
        this.root = root.toAbsolutePath().normalize();
        this.maxFileBytes = maxFileBytes;
        this.kind = kind;
    }

    /**
     * Tệp vượt giới hạn dung lượng khi đang chép vào kho. Đây là nhánh phòng thủ: kích thước từng tệp đã được chặn trước
     * bằng {@code MultipartFile.getSize()} ở tầng nghiệp vụ (413 tại đúng trường tệp), nên bình thường không tới được
     * đây. Không có tầng gọi nào đổi ngoại lệ này thành 413; nếu tới được thì nó thoát lên {@code GlobalExceptionHandler}
     * và ra lỗi chung 500 {@code INTERNAL_ERROR}.
     */
    public static class FileTooLargeException extends RuntimeException {

        public FileTooLargeException() {
            super("Tệp vượt dung lượng cho phép");
        }
    }

    /** Khóa hợp lệ nhưng tệp không còn trong kho; tầng gọi đổi thành 500 {@code *_FILE_MISSING}. */
    public static class FileMissingException extends RuntimeException {

        public FileMissingException() {
            super("Không tìm thấy tệp trong kho");
        }
    }

    /**
     * Ghi luồng vào kho. Đếm byte khi chép; vượt giới hạn thì dừng ngay (không đọc tiếp), xóa {@code .part} và ném
     * {@link FileTooLargeException}. Lỗi hệ thống tệp: xóa {@code .part} rồi ném {@link ApiException} 500 chung.
     * Không đóng {@code in}; không nạp cả tệp vào bộ nhớ.
     */
    public StoredFile store(InputStream in, DetectedType type) {
        String name = UUID.randomUUID().toString();
        String key = name + "." + type.extension();
        Path part = root.resolve(name + ".part");
        Path target = root.resolve(key);
        boolean moved = false;
        try {
            Files.createDirectories(root);
            long total = 0;
            try (OutputStream out = Files.newOutputStream(part, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                while (true) {
                    // đọc dư tối đa một byte so với giới hạn để phát hiện vượt mà không đọc tiếp
                    int wanted = (int) Math.min(buffer.length, maxFileBytes - total + 1);
                    int read = in.read(buffer, 0, wanted);
                    if (read < 0) {
                        break;
                    }
                    total += read;
                    if (total > maxFileBytes) {
                        throw new FileTooLargeException();
                    }
                    out.write(buffer, 0, read);
                }
            }
            Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
            moved = true;
            return new StoredFile(key, type.contentType(), total);
        } catch (IOException | UncheckedIOException e) {
            throw internalError("ghi", e);
        } finally {
            if (!moved) {
                deleteQuietly(part);
            }
        }
    }

    /** Xóa tệp theo khóa; tệp đã mất thì bỏ qua. Lỗi xóa chỉ được log (dùng khi dọn bù, không che lỗi gốc). */
    public void delete(String key) {
        Path path = resolve(key);
        try {
            Files.deleteIfExists(path);
        } catch (IOException | UncheckedIOException e) {
            log.error("Không xóa được tệp trong kho ({})", e.getClass().getSimpleName());
        }
    }

    /**
     * Mở tệp để đọc. Khóa thoát khỏi thư mục gốc (có dấu phân cách, {@code ..}, đường dẫn tuyệt đối) bị từ chối bằng
     * {@link IllegalArgumentException}. Tệp không còn thì {@link FileMissingException}; lỗi hệ thống tệp khác thì
     * {@link ApiException} 500 chung.
     */
    public InputStream open(String key) {
        Path path = resolve(key);
        try {
            if (!Files.exists(path)) {
                throw new FileMissingException();
            }
            if (!Files.isRegularFile(path)) {
                throw new IOException("không phải tệp thường");
            }
            return Files.newInputStream(path);
        } catch (NoSuchFileException e) {
            throw new FileMissingException();
        } catch (IOException | UncheckedIOException e) {
            throw internalError("đọc", e);
        }
    }

    /**
     * Làm sạch tên tệp gốc để lưu ở {@code file_name} và hiển thị: bỏ ký tự điều khiển và ký tự định dạng Unicode
     * ({@code Character.FORMAT}, ví dụ U+202E đảo chiều chữ, U+200B rộng bằng không), chỉ giữ phần sau dấu phân cách
     * thư mục cuối cùng ({@code /} hoặc {@code \}) nên {@code ../} biến mất, cắt còn tối đa 255 ký tự (không cắt giữa
     * cặp surrogate). Không còn gì thì dùng tên mặc định. Tên này chỉ để hiển thị, không bao giờ dùng làm tên lưu.
     * (Kho ảnh món không lưu tên gốc nên không gọi hàm này.)
     */
    public String sanitizeFileName(String original) {
        if (original == null) {
            return FALLBACK_NAME;
        }
        StringBuilder cleaned = new StringBuilder(original.length());
        original.codePoints().filter(codePoint -> !Character.isISOControl(codePoint)
                && Character.getType(codePoint) != Character.FORMAT)
                .forEach(cleaned::appendCodePoint);
        String name = cleaned.toString();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).strip();
        if (name.isEmpty() || name.chars().allMatch(c -> c == '.')) {
            return FALLBACK_NAME;
        }
        if (name.length() > MAX_NAME_LENGTH) {
            int end = MAX_NAME_LENGTH;
            if (Character.isHighSurrogate(name.charAt(end - 1))) {
                end--;
            }
            name = name.substring(0, end).stripTrailing();
        }
        return name.isEmpty() ? FALLBACK_NAME : name;
    }

    /** Đổi khóa thành đường dẫn trong thư mục gốc; từ chối khóa thoát khỏi gốc. Thông điệp lỗi không chứa khóa hay gốc. */
    Path resolve(String key) {
        if (key == null || key.isBlank() || key.indexOf('/') >= 0 || key.indexOf('\\') >= 0 || key.indexOf(':') >= 0
                || key.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Khóa tệp không hợp lệ");
        }
        Path resolved = root.resolve(key).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root) || !root.equals(resolved.getParent())) {
            throw new IllegalArgumentException("Khóa tệp không hợp lệ");
        }
        return resolved;
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException | UncheckedIOException e) {
            log.error("Không dọn được tệp tạm trong kho ({})", e.getClass().getSimpleName());
        }
    }

    private ApiException internalError(String operation, Exception cause) {
        // Chỉ tên lớp ngoại lệ: thông điệp và stack trace của lỗi hệ thống tệp chứa đường dẫn tuyệt đối
        log.error("Lỗi hệ thống tệp khi {} tệp {} ({})", operation, kind, cause.getClass().getSimpleName());
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "Đã xảy ra lỗi, vui lòng thử lại sau");
    }
}

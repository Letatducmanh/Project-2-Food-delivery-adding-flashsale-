package vn.giaodoan.restaurant.document;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.config.DocumentProperties;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.DocumentStorage;
import vn.giaodoan.restaurant.storage.FileTypeDetector;
import vn.giaodoan.restaurant.storage.StoredFile;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Nộp giấy tờ thay thế của chủ quán ({@code POST /restaurants/me/documents/{docType}}; contracts/restaurant-api.md mục 6;
 * FR-017, FR-025). Theo research.md D2, hàm {@link #upload} KHÔNG gắn {@code @Transactional}: kiểm tra và ghi tệp nằm
 * NGOÀI giao dịch DB, phần ghi DB ở bean riêng {@link DocumentUploadWriter} (giao dịch hẹp, tự dọn tệp mới khi rollback).
 *
 * <p>Thứ tự kiểm (mọi kiểm tra xong trước khi ghi bất kỳ tệp nào): có phần {@code file} (400) → kích thước (413, kèm
 * {@code errors[].field = file}) → rỗng hoặc loại theo nội dung (400 tại {@code file}) → quán và trạng thái (404, 409 qua
 * {@link DocumentRules#planUpload}; đây là đường nhanh, kiểm lại có khóa dòng trong {@link DocumentUploadWriter}) → ghi
 * tệp → giao dịch DB. Lỗi sau khi ghi tệp đều xóa tệp mới (và chỉ tệp mới); không bao giờ xóa tệp của giấy bị thay. Log
 * không ghi nội dung lỗi, thân yêu cầu hay đường dẫn kho.
 */
@Service
public class DocumentUploadService {

    private static final Logger log = LoggerFactory.getLogger(DocumentUploadService.class);
    private static final String FILE_FIELD = "file";

    private final RestaurantRepository restaurants;
    private final RestaurantDocumentRepository documents;
    private final FileTypeDetector detector;
    private final DocumentStorage storage;
    private final DocumentProperties documentProperties;
    private final DocumentUploadWriter writer;

    public DocumentUploadService(RestaurantRepository restaurants, RestaurantDocumentRepository documents,
            FileTypeDetector detector, DocumentStorage storage, DocumentProperties documentProperties,
            DocumentUploadWriter writer) {
        this.restaurants = restaurants;
        this.documents = documents;
        this.detector = detector;
        this.storage = storage;
        this.documentProperties = documentProperties;
        this.writer = writer;
    }

    public DocumentView upload(CurrentUser user, DocumentType type, MultipartFile file) {
        if (file == null) {
            throw fieldError(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    "Thiếu tệp giấy tờ");
        }
        long max = documentProperties.maxFileBytes();
        if (file.getSize() > max) {
            throw fieldError(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE, "Tệp tải lên quá lớn",
                    "Tệp vượt quá " + describeLimit(max));
        }
        if (file.isEmpty()) {
            throw fieldError(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    "Tệp không được rỗng");
        }
        DetectedType detected = detectType(file);
        if (detected == null) {
            throw fieldError(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    "Tệp phải là PDF, JPEG hoặc PNG");
        }

        precheck(user, type);

        StoredFile stored = store(file, detected);
        try {
            return writer.write(user.userId(), type, storage.sanitizeFileName(file.getOriginalFilename()), stored);
        } catch (RuntimeException e) {
            // Thường giao dịch hẹp đã tự xóa tệp ở afterCompletion; xóa lại ở đây phủ các lỗi trước khi giao dịch bắt đầu.
            deleteQuietly(stored);
            throw e;
        }
    }

    /**
     * Đường nhanh trước khi ghi tệp: chưa có quán thì {@code 404}; quán {@code PENDING} thì {@code 409 RESTAURANT_LOCKED};
     * quán {@code REJECTED} có giấy hiện hành {@code APPROVED} thì {@code 409 DOCUMENT_LOCKED}; quán {@code APPROVED}
     * tạm {@code 409 RESTAURANT_STATE_INVALID} (T078). Không khóa dòng: kết quả cuối cùng do {@link DocumentUploadWriter}
     * quyết dưới khóa dòng.
     */
    private void precheck(CurrentUser user, DocumentType type) {
        Restaurant restaurant = restaurants.findByOwnerId(user.userId()).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
        DocumentUploadWriter.requireUploadAllowed(restaurant.getApprovalStatus());
        DocumentRules.of(documents.findByRestaurantIdAndDocType(restaurant.getId(), type))
                .planUpload(restaurant.getApprovalStatus(), type);
    }

    private StoredFile store(MultipartFile file, DetectedType type) {
        try (InputStream in = file.getInputStream()) {
            return storage.store(in, type);
        } catch (IOException e) {
            log.error("Không đọc được tệp tải lên ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
    }

    /** Loại theo nội dung thật; {@code null} nếu không nhận diện được hoặc khai báo mâu thuẫn. */
    private DetectedType detectType(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return detector.detect(in, file.getContentType()).orElse(null);
        } catch (IOException | UncheckedIOException e) {
            log.error("Không đọc được tệp tải lên ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
    }

    private void deleteQuietly(StoredFile file) {
        try {
            storage.delete(file.key());
        } catch (RuntimeException e) {
            log.error("Không dọn được tệp của lần nộp lỗi ({})", e.getClass().getSimpleName());
        }
    }

    private static ApiException fieldError(HttpStatus status, ErrorCode code, String message, String fieldMessage) {
        return new ApiException(status, code, message, List.of(new FieldError(FILE_FIELD, fieldMessage)));
    }

    private static String describeLimit(long bytes) {
        long mib = 1024L * 1024L;
        return bytes % mib == 0 ? (bytes / mib) + " MiB" : bytes + " byte";
    }
}

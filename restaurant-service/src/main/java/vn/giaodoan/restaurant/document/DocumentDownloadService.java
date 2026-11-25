package vn.giaodoan.restaurant.document;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.storage.DocumentStorage;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Mở tệp giấy tờ để tải về (FR-012, FR-013, D11, D12). Dùng chung cho đường tải của chủ quán và của Admin (T061).
 * Giấy không tồn tại, không thuộc quán, hoặc người gọi không có quán đều cho cùng lỗi {@code 404 DOCUMENT_NOT_FOUND}
 * (không phân biệt được "không có" với "của người khác"). Tệp mất khỏi kho thì {@code 500 DOCUMENT_FILE_MISSING}, không
 * đổi dữ liệu, log chỉ ghi mã giấy tờ (không ghi đường dẫn hay tên khóa).
 */
@Service
public class DocumentDownloadService {

    private static final Logger log = LoggerFactory.getLogger(DocumentDownloadService.class);

    /** Giấy cùng luồng đọc tệp: người gọi PHẢI đóng {@code stream}. */
    public record Download(RestaurantDocument document, InputStream stream) {
    }

    private final RestaurantRepository restaurants;
    private final RestaurantDocumentRepository documents;
    private final DocumentStorage storage;

    public DocumentDownloadService(RestaurantRepository restaurants, RestaurantDocumentRepository documents,
            DocumentStorage storage) {
        this.restaurants = restaurants;
        this.documents = documents;
        this.storage = storage;
    }

    /** Đường của chủ quán: quán suy ra từ {@code ownerId}; chưa có quán thì cũng là {@code DOCUMENT_NOT_FOUND}. */
    public Download openForOwner(long ownerId, long documentId) {
        Long restaurantId = restaurants.findByOwnerId(ownerId).map(restaurant -> restaurant.getId())
                .orElseThrow(DocumentDownloadService::notFound);
        return open(restaurantId, documentId);
    }

    /**
     * Đường của Admin (đường 12): quán không tồn tại thì {@code 404 RESTAURANT_NOT_FOUND}; giấy không tồn tại hoặc không
     * thuộc quán {@code restaurantId} thì {@code 404 DOCUMENT_NOT_FOUND}. Admin tải được giấy của mọi chủ quán.
     */
    public Download openForAdmin(long restaurantId, long documentId) {
        if (!restaurants.existsById(restaurantId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND, "Không tìm thấy nhà hàng");
        }
        return open(restaurantId, documentId);
    }

    /** Mở tệp của giấy {@code documentId} thuộc quán {@code restaurantId}. */
    public Download open(long restaurantId, long documentId) {
        RestaurantDocument document = documents.findByIdAndRestaurantId(documentId, restaurantId)
                .orElseThrow(DocumentDownloadService::notFound);
        try {
            return new Download(document, storage.open(document.getStorageKey()));
        } catch (DocumentStorage.FileMissingException e) {
            log.error("Tệp của giấy tờ {} không còn trong kho", documentId);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.DOCUMENT_FILE_MISSING,
                    "Không đọc được tệp giấy tờ");
        }
    }

    /**
     * Ghi tệp ra phản hồi theo hợp đồng mục 7: {@code Content-Type} là loại đã lưu (không theo tên tệp gốc),
     * {@code Content-Disposition: attachment; filename*=UTF-8''<tên gốc đã làm sạch, mã hóa phần trăm>},
     * {@code X-Content-Type-Options: nosniff}, {@code Content-Security-Policy: default-src 'none'; sandbox},
     * {@code Cache-Control: private, no-store} (D11: tệp chỉ được tải về, không bao giờ được thực thi). Chép theo
     * luồng, không nạp cả tệp vào bộ nhớ; luồng của {@link DocumentStorage#open} luôn được đóng, kể cả khi lỗi giữa
     * chừng. Máy khách ngắt kết nối giữa chừng chỉ được log tên lớp ngoại lệ (không log đường dẫn).
     */
    public void send(Download download, HttpServletResponse response) {
        try (InputStream in = download.stream()) {
            RestaurantDocument document = download.document();
            response.setStatus(HttpStatus.OK.value());
            response.setContentType(document.getContentType());
            response.setHeader("Content-Disposition",
                    "attachment; filename*=UTF-8''" + percentEncode(document.getOriginalName()));
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Content-Security-Policy", "default-src 'none'; sandbox");
            response.setHeader("Cache-Control", "private, no-store");
            in.transferTo(response.getOutputStream());
        } catch (IOException e) {
            log.warn("Tải tệp giấy tờ bị ngắt giữa chừng ({})", e.getClass().getSimpleName());
        }
    }

    /** Mã hóa phần trăm theo RFC 5987 (giữ chữ, số và {@code !#$&+-.^_`|~}; mọi byte UTF-8 khác thành {@code %XX}). */
    static String percentEncode(String value) {
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            boolean plain = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || "!#$&+-.^_`|~".indexOf(c) >= 0;
            if (plain) {
                out.append((char) c);
            } else {
                out.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
        return out.toString();
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.DOCUMENT_NOT_FOUND, "Không tìm thấy giấy tờ");
    }
}

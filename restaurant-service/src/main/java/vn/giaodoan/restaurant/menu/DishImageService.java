package vn.giaodoan.restaurant.menu;

import java.io.InputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import vn.giaodoan.restaurant.storage.DishImageStorage;
import vn.giaodoan.restaurant.storage.FileStore;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Phục vụ byte ảnh món (contracts/dish-image.md mục 2, 3) cho cả ba đường ảnh: đường của chủ quán dùng chế độ
 * {@link Mode#PRIVATE}, đường công khai (US2) dùng {@link Mode#PUBLIC}. Người gọi đã tìm món và kiểm điều kiện xem được
 * (quyền sở hữu, trạng thái {@code APPROVED}, chưa xóa mềm) TRƯỚC khi gọi {@link #serve}: kiểm điều kiện trước, so
 * {@code ETag} sau, nên món không đủ điều kiện luôn {@code 404} và không bao giờ {@code 304}.
 *
 * <p>{@code Content-Type} suy từ đuôi KHÓA tệp do hệ thống sinh ({@code .png}, {@code .jpg}), không từ tên người dùng đặt.
 * Header an toàn: {@code inline}, {@code nosniff}, CSP {@code default-src 'none'; sandbox}. {@code ETag} là chính khóa tệp
 * (đổi mỗi khi ảnh đổi). Luồng đọc được mở trước khi trả phản hồi (tệp mất thành {@code 500 IMAGE_FILE_MISSING}) và được
 * Spring đóng sau khi ghi. Khóa tệp và đường dẫn nội bộ không vào thân lỗi hay log.
 */
@Service
public class DishImageService {

    /** Chế độ bộ nhớ đệm: riêng tư (đường có đăng nhập) hoặc công khai (thời hạn ngắn, D24). */
    public enum Mode {
        PRIVATE("private, no-cache"),
        PUBLIC("public, max-age=60");

        private final String cacheControl;

        Mode(String cacheControl) {
            this.cacheControl = cacheControl;
        }
    }

    private static final Logger log = LoggerFactory.getLogger(DishImageService.class);

    private final DishImageStorage storage;

    public DishImageService(DishImageStorage storage) {
        this.storage = storage;
    }

    /**
     * Trả ảnh của {@code dish}: {@code 304} không thân nếu {@code ifNoneMatch} khớp {@code ETag} (không mở tệp), ngược
     * lại {@code 200} với byte ảnh. Tệp mất khỏi kho thì {@code 500 IMAGE_FILE_MISSING}, không đổi dữ liệu.
     */
    public ResponseEntity<InputStreamResource> serve(Dish dish, Mode mode, String ifNoneMatch) {
        String key = dish.getImageKey();
        String etag = "\"" + key + "\"";
        if (matches(ifNoneMatch, etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).header(HttpHeaders.ETAG, etag)
                    .header(HttpHeaders.CACHE_CONTROL, mode.cacheControl).build();
        }
        InputStream stream;
        try {
            stream = storage.open(key);
        } catch (FileStore.FileMissingException e) {
            log.error("Tệp ảnh của món {} không còn trong kho", dish.getId());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.IMAGE_FILE_MISSING,
                    "Không đọc được ảnh món");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, contentTypeOf(key))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, mode.cacheControl)
                .header(HttpHeaders.ETAG, etag)
                .body(new InputStreamResource(stream));
    }

    /**
     * {@code image/png} hoặc {@code image/jpeg} theo đuôi khóa tệp; đuôi lạ (không xảy ra) thì loại chung chung. Dùng
     * lại ở tính năng 007 (ảnh quán).
     */
    public static String contentTypeOf(String key) {
        if (key.endsWith(".png")) {
            return "image/png";
        }
        if (key.endsWith(".jpg")) {
            return "image/jpeg";
        }
        return "application/octet-stream";
    }

    /**
     * {@code If-None-Match} khớp {@code etag}: danh sách phân tách dấu phẩy, chấp nhận {@code W/} và {@code *}. Dùng
     * lại ở tính năng 007 (ảnh quán).
     */
    public static boolean matches(String ifNoneMatch, String etag) {
        if (ifNoneMatch == null || ifNoneMatch.isBlank()) {
            return false;
        }
        for (String candidate : ifNoneMatch.split(",")) {
            String value = candidate.strip();
            if (value.equals("*")) {
                return true;
            }
            if (value.startsWith("W/")) {
                value = value.substring(2);
            }
            if (value.equals(etag)) {
                return true;
            }
        }
        return false;
    }
}

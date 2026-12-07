package vn.giaodoan.restaurant.restaurant;

import java.io.IOException;
import java.io.InputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import vn.giaodoan.restaurant.menu.DishImageService;
import vn.giaodoan.restaurant.storage.FileStore;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Phục vụ byte ảnh quán (tính năng 007, D69; contracts/merchant-media-api.md mục 4, contracts/public-image-api.md mục 3)
 * cho đường xem của chủ quán ({@link DishImageService.Mode#PRIVATE}) và đường công khai
 * ({@link DishImageService.Mode#PUBLIC}). Tiêu đề y hệt ảnh món của 005: {@code Content-Type} theo đuôi khóa do hệ thống
 * sinh, {@code inline}, {@code nosniff}, CSP {@code default-src 'none'; sandbox}, {@code ETag} là khóa tệp; thêm
 * {@code Content-Length} đúng kích thước tệp. Người gọi đã kiểm điều kiện xem được TRƯỚC khi gọi (điều kiện trước,
 * {@code ETag} sau). Tệp mất thì {@code 500 IMAGE_FILE_MISSING}; log chỉ ghi mã quán, không ghi khóa tệp.
 */
@Service
public class RestaurantImageService {

    private static final Logger log = LoggerFactory.getLogger(RestaurantImageService.class);

    private final RestaurantImageStorage storage;

    public RestaurantImageService(RestaurantImageStorage storage) {
        this.storage = storage;
    }

    /**
     * {@code 304} không thân nếu {@code ifNoneMatch} khớp (không mở tệp), ngược lại {@code 200} với byte ảnh. Luồng được
     * mở trước khi trả phản hồi và được Spring đóng sau khi ghi.
     */
    public ResponseEntity<InputStreamResource> serve(String key, long restaurantId, DishImageService.Mode mode,
            String ifNoneMatch) {
        String etag = "\"" + key + "\"";
        String cacheControl = mode == DishImageService.Mode.PRIVATE ? "private, no-cache" : "public, max-age=60";
        if (DishImageService.matches(ifNoneMatch, etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).header(HttpHeaders.ETAG, etag)
                    .header(HttpHeaders.CACHE_CONTROL, cacheControl).build();
        }
        InputStream stream;
        long length;
        try {
            stream = storage.open(key);
        } catch (FileStore.FileMissingException e) {
            throw fileMissing(restaurantId);
        }
        try {
            length = storage.size(key);
        } catch (FileStore.FileMissingException e) {
            closeQuietly(stream);
            throw fileMissing(restaurantId);
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, DishImageService.contentTypeOf(key))
                .header(HttpHeaders.CONTENT_LENGTH, Long.toString(length))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, cacheControl)
                .header(HttpHeaders.ETAG, etag)
                .body(new InputStreamResource(stream));
    }

    private static ApiException fileMissing(long restaurantId) {
        log.error("Tệp ảnh của quán {} không còn trong kho", restaurantId);
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.IMAGE_FILE_MISSING,
                "Không đọc được ảnh quán");
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException e) {
            log.warn("Không đóng được luồng ảnh quán ({})", e.getClass().getSimpleName());
        }
    }
}

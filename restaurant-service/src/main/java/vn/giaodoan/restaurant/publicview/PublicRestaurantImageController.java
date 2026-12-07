package vn.giaodoan.restaurant.publicview;

import java.util.regex.Pattern;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.menu.DishImageService;
import vn.giaodoan.restaurant.restaurant.ImageSlot;
import vn.giaodoan.restaurant.restaurant.RestaurantImageService;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Đường ảnh CÔNG KHAI của quán (tính năng 007, D69; contracts/public-image-api.md): {@code GET /restaurants/{id}/logo} và
 * {@code /cover}, không đòi vai trò, không đọc danh tính, không đệm Redis. Chỉ quán {@code APPROVED} có ảnh đó trả ảnh;
 * mọi trường hợp khác (không tồn tại, chưa duyệt, bị từ chối, chưa có ảnh, mã không phải số hoặc quá 64 bit) cho CÙNG
 * {@code 404 RESTAURANT_NOT_FOUND} "Không tìm thấy ảnh quán". Điều kiện kiểm trước khi so {@code ETag} nên quán ẩn không
 * bao giờ nhận {@code 304}. {@code HEAD} đi cùng {@code GET}; phương thức khác {@code 405}.
 */
@RestController
public class PublicRestaurantImageController {

    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private final PublicRestaurantQuery restaurants;
    private final RestaurantImageService images;

    public PublicRestaurantImageController(PublicRestaurantQuery restaurants, RestaurantImageService images) {
        this.restaurants = restaurants;
        this.images = images;
    }

    @GetMapping("/restaurants/{id}/logo")
    public ResponseEntity<InputStreamResource> logo(@PathVariable("id") String rawId,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        return serve(rawId, ImageSlot.LOGO, ifNoneMatch);
    }

    @GetMapping("/restaurants/{id}/cover")
    public ResponseEntity<InputStreamResource> cover(@PathVariable("id") String rawId,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        return serve(rawId, ImageSlot.COVER, ifNoneMatch);
    }

    private ResponseEntity<InputStreamResource> serve(String rawId, ImageSlot slot, String ifNoneMatch) {
        long id = restaurantId(rawId);
        String key = restaurants.imageKey(id, slot).orElseThrow(PublicRestaurantImageController::imageNotFound);
        return images.serve(key, id, DishImageService.Mode.PUBLIC, ifNoneMatch);
    }

    /** Chữ số vừa 64 bit ({@code 007} là {@code 7}); sai thì cùng {@code 404} với quán không có ảnh. */
    private static long restaurantId(String raw) {
        if (DIGITS.matcher(raw).matches()) {
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException tooLarge) {
                // vượt phạm vi 64 bit
            }
        }
        throw imageNotFound();
    }

    private static ApiException imageNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND, "Không tìm thấy ảnh quán");
    }
}

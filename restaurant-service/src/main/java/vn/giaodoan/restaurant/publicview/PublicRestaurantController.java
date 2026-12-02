package vn.giaodoan.restaurant.publicview;

import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import vn.giaodoan.restaurant.cache.PublicCache;
import vn.giaodoan.restaurant.cache.PublicCacheKeys;
import vn.giaodoan.restaurant.config.PublicCacheProperties;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Đường đọc công khai về quán (specs/006-khach-xem-quan/contracts/public-api.md). Không cần đăng nhập và không đọc
 * header danh tính: phản hồi giống nhau với mọi người gọi (FR-005). Chi tiết và thực đơn đọc qua đệm (FR-019); danh sách
 * không đệm. Không đặt {@code Cache-Control} (research.md D56).
 */
@RestController
public class PublicRestaurantController {

    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private static final TypeReference<PublicRestaurantDetail> DETAIL = new TypeReference<>() {
    };
    private static final TypeReference<PublicMenu> MENU = new TypeReference<>() {
    };

    private final PublicRestaurantQuery restaurants;
    private final PublicCache cache;
    private final PublicCacheProperties cacheProperties;

    PublicRestaurantController(PublicRestaurantQuery restaurants, PublicCache cache,
            PublicCacheProperties cacheProperties) {
        this.restaurants = restaurants;
        this.cache = cache;
        this.cacheProperties = cacheProperties;
    }

    /**
     * {@code GET /restaurants}: danh sách quán đã duyệt, quán đang mở đứng trước; lọc theo một loại hình khi có
     * {@code cuisine}, lọc theo từ khóa khi có {@code q} (tùy chọn ở đường này). Tham số {@code cuisine} đọc bằng
     * {@code getParameterValues} để dấu phẩy không bị tách thành nhiều giá trị (research.md D53).
     */
    @GetMapping("/restaurants")
    public PageResponse<PublicRestaurantItem> list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "minPrice", required = false) String minPrice,
            @RequestParam(name = "maxPrice", required = false) String maxPrice,
            HttpServletRequest request) {
        PublicSearchParams params = PublicSearchParams.of(page, size, request.getParameterValues("cuisine"),
                restaurants::activeCuisineId, q, false, minPrice, maxPrice);
        PublicRestaurantQuery.Slice slice = restaurants.list(params);
        return new PageResponse<>(slice.items(), params.page(), params.size(), slice.totalElements(),
                params.totalPages(slice.totalElements()));
    }

    /** {@code GET /restaurants/{id}}: chi tiết một quán đã duyệt. */
    @GetMapping("/restaurants/{id}")
    public PublicRestaurantDetail detail(@PathVariable("id") String rawId) {
        long id = restaurantId(rawId);
        return cache.readRestaurant(id, PublicCacheKeys.detail(id), DETAIL, PublicRestaurantDetail::isComplete,
                cacheProperties.restaurantTtl(), () -> restaurants.detail(id))
                .orElseThrow(PublicRestaurantController::restaurantNotFound);
    }

    /** {@code GET /restaurants/{id}/menu}: thực đơn của một quán đã duyệt, trả đủ, không phân trang. */
    @GetMapping("/restaurants/{id}/menu")
    public PublicMenu menu(@PathVariable("id") String rawId) {
        long id = restaurantId(rawId);
        return cache.readRestaurant(id, PublicCacheKeys.menu(id), MENU, PublicMenu::isComplete,
                cacheProperties.restaurantTtl(), () -> restaurants.menu(id))
                .orElseThrow(PublicRestaurantController::restaurantNotFound);
    }

    /**
     * Mã quán là chuỗi chữ số trong phạm vi 64 bit ({@code 007} là {@code 7}); mọi chuỗi khác cho cùng phản hồi "không
     * tìm thấy" như quán không tồn tại (research.md D55).
     */
    private static long restaurantId(String raw) {
        if (DIGITS.matcher(raw).matches()) {
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException tooLarge) {
                // vượt phạm vi 64 bit
            }
        }
        throw restaurantNotFound();
    }

    private static ApiException restaurantNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND, "Không tìm thấy quán");
    }
}

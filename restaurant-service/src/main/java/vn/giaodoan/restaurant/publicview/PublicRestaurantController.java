package vn.giaodoan.restaurant.publicview;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Đường đọc công khai về quán (specs/006-khach-xem-quan/contracts/public-api.md). Không cần đăng nhập và không đọc
 * header danh tính: phản hồi giống nhau với mọi người gọi (FR-005).
 */
@RestController
public class PublicRestaurantController {

    private final PublicRestaurantQuery restaurants;

    PublicRestaurantController(PublicRestaurantQuery restaurants) {
        this.restaurants = restaurants;
    }

    /** {@code GET /restaurants}: danh sách quán đã duyệt, quán đang mở đứng trước. */
    @GetMapping("/restaurants")
    public PageResponse<PublicRestaurantItem> list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        PublicSearchParams params = PublicSearchParams.of(page, size);
        PublicRestaurantQuery.Slice slice = restaurants.list(params);
        return new PageResponse<>(slice.items(), params.page(), params.size(), slice.totalElements(),
                params.totalPages(slice.totalElements()));
    }
}

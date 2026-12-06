package vn.giaodoan.restaurant.publicview;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * {@code GET /dishes}: tìm món công khai bằng từ khóa (specs/006-khach-xem-quan/contracts/public-api.md mục 3). Không
 * cần đăng nhập, không đọc header danh tính, không đệm. Không đụng đường ảnh {@code GET /dishes/{id}/image} của tính
 * năng 005 (lớp {@code PublicDishImageController}).
 */
@RestController
public class PublicDishController {

    private final PublicDishQuery dishes;
    private final PublicRestaurantQuery restaurants;

    PublicDishController(PublicDishQuery dishes, PublicRestaurantQuery restaurants) {
        this.dishes = dishes;
        this.restaurants = restaurants;
    }

    /** Món khớp từ khóa (bắt buộc), lọc thêm theo một loại hình khi có {@code cuisine}. */
    @GetMapping("/dishes")
    public PageResponse<PublicDishItem> search(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "minPrice", required = false) String minPrice,
            @RequestParam(name = "maxPrice", required = false) String maxPrice,
            HttpServletRequest request) {
        PublicSearchParams params = PublicSearchParams.of(page, size, request.getParameterValues("cuisine"),
                restaurants::activeCuisineId, q, true, minPrice, maxPrice);
        PublicDishQuery.Slice slice = dishes.search(params);
        return new PageResponse<>(slice.items(), params.page(), params.size(), slice.totalElements(),
                params.totalPages(slice.totalElements()));
    }
}

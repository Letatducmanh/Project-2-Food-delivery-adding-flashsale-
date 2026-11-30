package vn.giaodoan.restaurant.menu;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Các đường món của chủ quán ({@code /restaurants/me/dishes/**}; vai trò {@code MERCHANT} do {@code RoleInterceptor}
 * kiểm; contracts/menu-api.md mục 2, 3 và contracts/dish-image.md). Quán luôn suy ra từ {@link CurrentUser#userId()},
 * không nhận mã quán từ người gọi. {@code {dishId}} nhận chuỗi rồi tự phân tích để mã sai định dạng cho
 * {@code 404 DISH_NOT_FOUND} (cùng thân lỗi với món không có) thay vì {@code 400} của bộ chuyển kiểu.
 */
@RestController
@RequestMapping("/restaurants/me/dishes")
public class MerchantDishController {

    private final MerchantDishService service;

    public MerchantDishController(MerchantDishService service) {
        this.service = service;
    }

    /** Đường 6: danh sách món (mục 3); {@code page}, {@code size} sai là {@code 400} (D33). */
    @GetMapping
    public PageResponse<DishView> list(CurrentUser user,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return service.list(user, page, size);
    }

    /** Đường 7: thêm món (mục 2): {@code 201} + {@link DishView}. Không phải multipart thì {@code 415}. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DishView> create(CurrentUser user, @ModelAttribute DishForm form) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(user, form));
    }

    /** Đường 8: xem một món. */
    @GetMapping("/{dishId}")
    public DishView get(CurrentUser user, @PathVariable("dishId") String dishId) {
        return service.get(user, dishId);
    }

    /** Đường 9: sửa tên, mô tả, ảnh (mục 4): {@code 200} + {@link DishView}. Không phải multipart thì {@code 415}. */
    @PutMapping(value = "/{dishId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DishView edit(CurrentUser user, @PathVariable("dishId") String dishId, @ModelAttribute EditDishForm form) {
        return service.edit(user, dishId, form);
    }

    /**
     * Đường 11: đổi hoặc bỏ danh mục (mục 6): {@code 200} + {@link DishView}. Thân không bắt buộc ở tầng gắn dữ liệu để
     * thân thiếu hẳn cho {@code 400} tại {@code version}.
     */
    @PutMapping("/{dishId}/category")
    public DishView changeCategory(CurrentUser user, @PathVariable("dishId") String dishId,
            @RequestBody(required = false) DishCategoryRequest request) {
        return service.changeCategory(user, dishId, request);
    }

    /** Đường 10: đổi giá (mục 5): {@code 200} + {@link DishView}. */
    @PutMapping("/{dishId}/price")
    public DishView changePrice(CurrentUser user, @PathVariable("dishId") String dishId,
            @RequestBody(required = false) PriceRequest request) {
        return service.changePrice(user, dishId, request);
    }

    /** Đường 12: còn món, hết món (mục 7): {@code 200} + {@link DishView}. */
    @PutMapping("/{dishId}/availability")
    public DishView setAvailability(CurrentUser user, @PathVariable("dishId") String dishId,
            @RequestBody(required = false) AvailabilityRequest request) {
        return service.setAvailability(user, dishId, request);
    }

    /** Đường 13: xóa món, xóa mềm (mục 8): {@code 204}. */
    @DeleteMapping("/{dishId}")
    public ResponseEntity<Void> delete(CurrentUser user, @PathVariable("dishId") String dishId) {
        service.delete(user, dishId);
        return ResponseEntity.noContent().build();
    }

    /** Đường 14: ảnh món (byte ảnh, chế độ riêng tư); {@code GET} và {@code HEAD}, phương thức khác {@code 405}. */
    @GetMapping("/{dishId}/image")
    public ResponseEntity<InputStreamResource> image(CurrentUser user, @PathVariable("dishId") String dishId,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        return service.image(user, dishId, ifNoneMatch);
    }
}

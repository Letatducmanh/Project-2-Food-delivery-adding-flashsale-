package vn.giaodoan.restaurant.admin;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Các đường kiểm duyệt món của Admin ({@code /admin/dishes/**} và {@code /admin/restaurants/{restaurantId}/dishes}; vai
 * trò {@code ADMIN} do {@code RoleInterceptor} kiểm; contracts/admin-dish-api.md đường 15 đến 21). {@code X-User-Id} là
 * {@code adminId}. Đường {@code /dishes/pending} là chuỗi cố định nên luôn được chọn trước đường biến
 * {@code /dishes/{dishId}}. {@code {dishId}} và {@code {restaurantId}} nhận chuỗi rồi tự phân tích để mã sai định dạng cho
 * {@code 404}. Lý do từ chối và lý do gỡ được kiểm trước khi vào dịch vụ nên lỗi dữ liệu (400) đi trước lỗi tìm món và
 * trạng thái.
 */
@RestController
@RequestMapping("/admin")
public class AdminDishController {

    private final AdminDishService service;

    public AdminDishController(AdminDishService service) {
        this.service = service;
    }

    @GetMapping("/dishes/pending")
    public PageResponse<PendingDishItem> pending(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return service.pending(page, size);
    }

    /** Đường 18: món chưa xóa mềm của một quán, lọc tùy chọn theo {@code status}. */
    @GetMapping("/restaurants/{restaurantId}/dishes")
    public PageResponse<AdminRestaurantDishItem> byRestaurant(@PathVariable("restaurantId") String restaurantId,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return service.listByRestaurant(restaurantId, status, page, size);
    }

    @GetMapping("/dishes/{dishId}")
    public AdminDishView detail(@PathVariable("dishId") String dishId) {
        return service.detail(dishId);
    }

    @GetMapping("/dishes/{dishId}/image")
    public ResponseEntity<InputStreamResource> image(@PathVariable("dishId") String dishId,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        return service.image(dishId, ifNoneMatch);
    }

    @PostMapping("/dishes/{dishId}/approve")
    public AdminDishView approve(CurrentUser admin, @PathVariable("dishId") String dishId) {
        return service.approve(admin.userId(), dishId);
    }

    @PostMapping("/dishes/{dishId}/reject")
    public AdminDishView reject(CurrentUser admin, @PathVariable("dishId") String dishId,
            @RequestBody(required = false) ReviewRequest request) {
        String reason = ReviewRequest.validReason(request);
        return service.reject(admin.userId(), dishId, reason);
    }

    /** Đường 21: gỡ món đã duyệt vi phạm kèm lý do (mục 6). */
    @PostMapping("/dishes/{dishId}/remove")
    public AdminDishView remove(CurrentUser admin, @PathVariable("dishId") String dishId,
            @RequestBody(required = false) ReviewRequest request) {
        String reason = ReviewRequest.validReason(request);
        return service.remove(admin.userId(), dishId, reason);
    }
}

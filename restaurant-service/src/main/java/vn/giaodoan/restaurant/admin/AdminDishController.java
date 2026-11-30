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
 * Các đường kiểm duyệt món của Admin ({@code /admin/dishes/**}; vai trò {@code ADMIN} do {@code RoleInterceptor} kiểm;
 * contracts/admin-dish-api.md đường 15, 16, 17, 19, 20). {@code X-User-Id} là {@code adminId}. Đường {@code /pending} là
 * chuỗi cố định nên luôn được chọn trước đường biến {@code /{dishId}}. {@code {dishId}} nhận chuỗi rồi tự phân tích để mã
 * sai định dạng cho {@code 404 DISH_NOT_FOUND}. Lý do từ chối được kiểm trước khi vào dịch vụ nên lỗi dữ liệu (400) đi
 * trước lỗi tìm món và trạng thái.
 */
@RestController
@RequestMapping("/admin/dishes")
public class AdminDishController {

    private final AdminDishService service;

    public AdminDishController(AdminDishService service) {
        this.service = service;
    }

    @GetMapping("/pending")
    public PageResponse<PendingDishItem> pending(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return service.pending(page, size);
    }

    @GetMapping("/{dishId}")
    public AdminDishView detail(@PathVariable("dishId") String dishId) {
        return service.detail(dishId);
    }

    @GetMapping("/{dishId}/image")
    public ResponseEntity<InputStreamResource> image(@PathVariable("dishId") String dishId,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        return service.image(dishId, ifNoneMatch);
    }

    @PostMapping("/{dishId}/approve")
    public AdminDishView approve(CurrentUser admin, @PathVariable("dishId") String dishId) {
        return service.approve(admin.userId(), dishId);
    }

    @PostMapping("/{dishId}/reject")
    public AdminDishView reject(CurrentUser admin, @PathVariable("dishId") String dishId,
            @RequestBody(required = false) ReviewRequest request) {
        String reason = ReviewRequest.validReason(request);
        return service.reject(admin.userId(), dishId, reason);
    }
}

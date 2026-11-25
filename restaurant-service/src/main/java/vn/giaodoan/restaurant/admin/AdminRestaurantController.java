package vn.giaodoan.restaurant.admin;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.document.DocumentDownloadService;
import vn.giaodoan.restaurant.document.DocumentView;
import vn.giaodoan.restaurant.restaurant.RestaurantView;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Các đường của Admin trên hàng chờ, hồ sơ và giấy tờ ({@code /admin/restaurants/**}; vai trò {@code ADMIN} do
 * {@code RoleInterceptor} kiểm; contracts/restaurant-api.md mục 9 đến 16). {@code X-User-Id} là {@code adminId}. Đường
 * {@code /pending} là chuỗi cố định nên luôn được chọn trước đường biến {@code /{id}}. Thân từ chối được kiểm
 * ({@code reason}) trước khi vào dịch vụ nên lỗi dữ liệu (400) đi trước lỗi trạng thái (409). Đường {@code pending-documents}
 * (mục 10) cũng là chuỗi cố định.
 */
@RestController
@RequestMapping("/admin/restaurants")
public class AdminRestaurantController {

    private final AdminReviewService service;
    private final DocumentDownloadService downloads;

    public AdminRestaurantController(AdminReviewService service, DocumentDownloadService downloads) {
        this.service = service;
        this.downloads = downloads;
    }

    @GetMapping("/pending")
    public PageResponse<PendingRestaurantItem> pending(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return service.pending(page, size);
    }

    /** Mục 10: chuỗi cố định nên thắng đường biến {@code /{id}}. */
    @GetMapping("/pending-documents")
    public PageResponse<PendingDocumentsItem> pendingDocuments(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return service.listRestaurantsWithPendingDocuments(page, size);
    }

    @GetMapping("/{id}")
    public RestaurantView detail(@PathVariable("id") long id) {
        return service.detail(id);
    }

    /** Tải tệp giấy tờ (stream, luồng đọc luôn được đóng): dùng lại {@link DocumentDownloadService}. */
    @GetMapping("/{id}/documents/{documentId}/file")
    public void download(@PathVariable("id") long id, @PathVariable("documentId") long documentId,
            HttpServletResponse response) {
        downloads.send(downloads.openForAdmin(id, documentId), response);
    }

    @PostMapping("/{id}/documents/{documentId}/approve")
    public DocumentView approveDocument(CurrentUser admin, @PathVariable("id") long id,
            @PathVariable("documentId") long documentId) {
        return service.approveDocument(admin.userId(), id, documentId);
    }

    @PostMapping("/{id}/documents/{documentId}/reject")
    public DocumentView rejectDocument(CurrentUser admin, @PathVariable("id") long id,
            @PathVariable("documentId") long documentId, @RequestBody(required = false) ReviewRequest request) {
        String reason = ReviewRequest.validReason(request);
        return service.rejectDocument(admin.userId(), id, documentId, reason);
    }

    @PostMapping("/{id}/approve")
    public RestaurantView approveRestaurant(CurrentUser admin, @PathVariable("id") long id) {
        return service.approveRestaurant(admin.userId(), id);
    }

    @PostMapping("/{id}/reject")
    public RestaurantView rejectRestaurant(CurrentUser admin, @PathVariable("id") long id,
            @RequestBody(required = false) ReviewRequest request) {
        String reason = ReviewRequest.validReason(request);
        return service.rejectRestaurant(admin.userId(), id, reason);
    }
}

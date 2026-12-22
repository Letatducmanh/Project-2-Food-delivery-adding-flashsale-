package vn.giaodoan.flashsale.item;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.flashsale.security.CurrentUser;
import vn.giaodoan.flashsale.web.PageResponse;

/**
 * API duyệt đăng ký của Admin (contracts/admin-api.md mục 5–7; FR-209–FR-211). Chỉ {@code ADMIN} vào được. Không có
 * đường gỡ món hay xóa đăng ký (UC35.3 ngoài phạm vi, FR-212). {@code {sessionId}} và {@code {itemId}} không phải số là
 * {@code 404} (xem {@code GlobalExceptionHandler}).
 */
@RestController
@RequestMapping("/admin")
public class AdminItemController {

    private final ItemQueryService queries;
    private final ItemReviewService review;

    public AdminItemController(ItemQueryService queries, ItemReviewService review) {
        this.queries = queries;
        this.review = review;
    }

    @GetMapping("/sessions/{sessionId}/items")
    public PageResponse<AdminItemView> sessionItems(@PathVariable long sessionId,
            @RequestParam(required = false) String status, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return queries.sessionItems(sessionId, status, page, size);
    }

    @PostMapping("/items/{itemId}/approve")
    public AdminItemView approve(CurrentUser admin, @PathVariable long itemId) {
        return review.approve(itemId, admin.userId());
    }

    @PostMapping("/items/{itemId}/reject")
    public AdminItemView reject(CurrentUser admin, @PathVariable long itemId, @RequestBody RejectItemRequest request) {
        return review.reject(itemId, admin.userId(), request.reason());
    }
}

package vn.giaodoan.flashsale.item;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.flashsale.security.CurrentUser;
import vn.giaodoan.flashsale.session.MerchantSessionView;
import vn.giaodoan.flashsale.web.PageResponse;

/**
 * API của chủ quán (contracts/merchant-api.md; FR-201–FR-208). Chỉ {@code MERCHANT} vào được ({@code RoleInterceptor}).
 * Cố ý KHÔNG có đường sửa, xóa hay gỡ đăng ký (FR-207, FR-212).
 */
@RestController
@RequestMapping("/merchant")
public class MerchantController {

    private final ItemRegistrationService registration;
    private final ItemQueryService queries;

    public MerchantController(ItemRegistrationService registration, ItemQueryService queries) {
        this.registration = registration;
        this.queries = queries;
    }

    @GetMapping("/sessions")
    public PageResponse<MerchantSessionView> sessions(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return queries.openSessions(page, size);
    }

    @GetMapping("/items")
    public PageResponse<MerchantItemView> items(CurrentUser merchant, @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return queries.myItems(merchant.userId(), sessionId, page, size);
    }

    @PostMapping("/items")
    public ResponseEntity<MerchantItemView> register(CurrentUser merchant, @RequestBody RegisterItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(registration.register(merchant.userId(), request));
    }
}

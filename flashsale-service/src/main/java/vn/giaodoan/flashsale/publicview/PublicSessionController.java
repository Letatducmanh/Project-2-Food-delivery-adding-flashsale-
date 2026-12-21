package vn.giaodoan.flashsale.publicview;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Đường công khai duy nhất của service (UC05; FR-004, FR-308; research.md D187, D200; contracts/public-api.md):
 * {@code GET /sessions} (và {@code HEAD}, do Spring MVC tự ánh xạ từ {@code GET}). Mọi phương thức khác trả
 * {@code 405 METHOD_NOT_ALLOWED} qua khung xử lý lỗi chung. Không đọc {@code X-User-*}: không có tham số danh tính nào.
 * Phản hồi có {@code Cache-Control: no-store} vì số suất thay đổi liên tục.
 */
@RestController
public class PublicSessionController {

    private final PublicSessionService service;

    public PublicSessionController(PublicSessionService service) {
        this.service = service;
    }

    @GetMapping("/sessions")
    public ResponseEntity<PublicSessionsResponse> sessions() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
    }
}

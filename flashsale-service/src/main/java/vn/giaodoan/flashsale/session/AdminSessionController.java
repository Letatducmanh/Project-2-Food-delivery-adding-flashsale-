package vn.giaodoan.flashsale.session;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.flashsale.security.CurrentUser;
import vn.giaodoan.flashsale.web.PageResponse;

/**
 * API quản lý phiên của Admin (contracts/admin-api.md mục 1–4; FR-101–FR-106). Chỉ {@code ADMIN} vào được ({@code
 * RoleInterceptor}). {@code {sessionId}} không phải số là {@code 404 SESSION_NOT_FOUND} (xem {@code
 * GlobalExceptionHandler}). Đường {@code GET /admin/sessions/{sessionId}/items} nằm ở {@code AdminItemController}.
 */
@RestController
@RequestMapping("/admin/sessions")
public class AdminSessionController {

    private final SessionService service;

    public AdminSessionController(SessionService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<AdminSessionView> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(status, page, size);
    }

    @PostMapping
    public ResponseEntity<AdminSessionView> create(CurrentUser admin, @RequestBody SessionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(admin.userId(), request));
    }

    @PutMapping("/{sessionId}")
    public AdminSessionView update(@PathVariable long sessionId, @RequestBody UpdateSessionRequest request) {
        return service.update(sessionId, request);
    }

    @PostMapping("/{sessionId}/cancel")
    public AdminSessionView cancel(@PathVariable long sessionId, @RequestBody CancelSessionRequest request) {
        return service.cancel(sessionId, request);
    }
}

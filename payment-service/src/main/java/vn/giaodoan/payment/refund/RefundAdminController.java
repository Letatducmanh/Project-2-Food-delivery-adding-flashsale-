package vn.giaodoan.payment.refund;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.payment.security.CurrentUser;
import vn.giaodoan.payment.web.FieldChecks;
import vn.giaodoan.payment.web.PageResponse;

/**
 * Hai đường quản trị lệnh hoàn (củng cố sau 011, việc 3; contracts/payment-api.md mục 7): vai trò {@code ADMIN} do
 * {@code RoleInterceptor} kiểm. {@code X-User-Id} là mã Admin, chỉ để ghi nhật ký.
 */
@RestController
@RequestMapping("/admin/refunds")
public class RefundAdminController {

    private final RefundAdminService service;

    public RefundAdminController(RefundAdminService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<RefundView> list(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return service.list(status, page, size);
    }

    /** Không có thân yêu cầu. {@code 200} kèm lệnh sau lần chạy lại, cả khi cổng lại từ chối (lệnh vẫn {@code FAILED}). */
    @PostMapping("/{refundId}/retry")
    public RefundView retry(CurrentUser admin, @PathVariable long refundId) {
        if (refundId <= 0) {
            throw FieldChecks.invalid();
        }
        return service.retry(admin.userId(), refundId);
    }
}

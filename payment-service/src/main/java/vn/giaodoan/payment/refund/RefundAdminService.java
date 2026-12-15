package vn.giaodoan.payment.refund;

import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.giaodoan.payment.config.RefundProperties;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ErrorCode;
import vn.giaodoan.payment.web.FieldChecks;
import vn.giaodoan.payment.web.PageResponse;

/**
 * Đường quản trị của lệnh hoàn (củng cố sau 011, việc 3). {@link #retry} chạy lại lệnh {@code FAILED} bằng ĐÚNG MỘT lần gọi
 * cổng: (1) một câu UPDATE có điều kiện mở lại lệnh ({@link RefundStore#reopenFailed}), tự commit; (2) gọi
 * {@link RefundService#execute} (giao dịch riêng, {@code REQUIRES_NEW}) nên lớp này KHÔNG được có {@code @Transactional}:
 * nếu bước (1) còn nằm trong giao dịch chưa commit thì (2) không thấy lệnh {@code PENDING}. Logic hoàn tiền không viết lại.
 *
 * <p>Nếu bộ quét lấy lệnh vừa mở trước bước (2): {@code lockPending ... SKIP LOCKED} bảo đảm chỉ một bên gọi cổng, bên còn lại
 * không làm gì; lớp này đọc lại trạng thái sau cùng rồi trả về.
 */
@Service
public class RefundAdminService {

    private static final Logger log = LoggerFactory.getLogger(RefundAdminService.class);

    private static final Set<String> STATUSES = Set.of("PENDING", "SUCCESS", "FAILED");

    private final RefundStore store;
    private final RefundService refunds;
    private final RefundProperties properties;

    public RefundAdminService(RefundStore store, RefundService refunds, RefundProperties properties) {
        this.store = store;
        this.refunds = refunds;
        this.properties = properties;
    }

    /** {@code status} rỗng ({@code null}) là {@code FAILED}; giá trị lạ hoặc {@code page}/{@code size} sai là 400. */
    public PageResponse<RefundView> list(String status, int page, int size) {
        String wanted = status == null ? "FAILED" : status;
        if (!STATUSES.contains(wanted)) {
            throw FieldChecks.invalid();
        }
        if (page < 0 || size < 1 || size > PageResponse.MAX_SIZE) {
            throw FieldChecks.invalid();
        }
        long total = store.countByStatus(wanted);
        int totalPages = (int) ((total + size - 1) / size);
        return new PageResponse<>(store.findViews(wanted, (int) Math.min((long) page * size, Integer.MAX_VALUE), size),
                page, size, total, totalPages);
    }

    /** Chạy lại lệnh {@code FAILED}: 404 nếu không có, 409 nếu không còn {@code FAILED}; ngược lại trả lệnh sau lần gọi cổng. */
    public RefundView retry(long adminId, long refundId) {
        RefundView before = store.findView(refundId).orElseThrow(RefundAdminService::notFound);
        if (store.reopenFailed(refundId, properties.maxAttempts()) != 1) {
            // Bên khác vừa mở hoặc đã xong: đọc lại trạng thái thật rồi báo
            RefundView now = store.findView(refundId).orElseThrow(RefundAdminService::notFound);
            log.info("Admin {} chạy lại lệnh hoàn {} nhưng lệnh đang {} (trước đó {}): không gọi cổng", adminId,
                    refundId, now.status(), before.status());
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.REFUND_NOT_FAILED,
                    "Chỉ chạy lại được lệnh hoàn đang FAILED", Map.of("currentStatus", now.status()));
        }
        refunds.execute(refundId);
        RefundView after = store.findView(refundId).orElseThrow(RefundAdminService::notFound);
        log.info("Admin {} đã chạy lại lệnh hoàn {} (đơn {}): kết quả {}", adminId, refundId, after.orderCode(),
                after.status());
        return after;
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.REFUND_NOT_FOUND, "Không tìm thấy lệnh hoàn");
    }
}

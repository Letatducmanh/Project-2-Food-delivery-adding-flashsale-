package vn.giaodoan.flashsale.item;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.flashsale.session.SessionStatus;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Admin duyệt hoặc từ chối đăng ký (UC35.1, UC35.2; FR-210, FR-211; contracts/admin-api.md mục 6–7; research.md D190).
 * Chỉ khi đăng ký {@code PENDING} VÀ phiên {@code SCHEDULED}. Một giao dịch ngắn: đọc hàng phiên bằng {@code FOR SHARE}
 * (việc mở phiên chờ giao dịch này), kiểm {@code SCHEDULED}, rồi {@code UPDATE ... WHERE status = 'PENDING'}: hai Admin xử
 * lý cùng đăng ký thì đúng một bên thấy 1 dòng, bên kia 0 dòng và nhận {@code 409 ITEM_ALREADY_REVIEWED}, không ghi đè.
 */
@Service
public class ItemReviewService {

    static final int REASON_MAX = 500;

    private final FlashSaleItemRepository items;
    private final TransactionTemplate tx;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ItemReviewService(FlashSaleItemRepository items, TransactionTemplate tx, JdbcTemplate jdbc, Clock clock) {
        this.items = items;
        this.tx = tx;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public AdminItemView approve(long itemId, long adminId) {
        return review(itemId, adminId, ItemStatus.APPROVED, null);
    }

    public AdminItemView reject(long itemId, long adminId, String reason) {
        String trimmed = reason == null ? "" : reason.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length < 1 || length > REASON_MAX) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    List.of(new FieldError("reason", "Lý do từ chối phải từ 1 đến " + REASON_MAX + " ký tự")));
        }
        return review(itemId, adminId, ItemStatus.REJECTED, trimmed);
    }

    private AdminItemView review(long itemId, long adminId, ItemStatus target, String note) {
        Instant now = clock.instant();
        SessionStatus sessionStatus = tx.execute(status -> {
            List<Long> sessionIds = jdbc.queryForList("SELECT session_id FROM flash_sale_items WHERE id = ?", Long.class,
                    itemId);
            if (sessionIds.isEmpty()) {
                throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.ITEM_NOT_FOUND, "Không tìm thấy đăng ký");
            }
            SessionStatus session = SessionStatus.valueOf(jdbc.queryForObject(
                    "SELECT status FROM flash_sale_sessions WHERE id = ? FOR SHARE", String.class, sessionIds.get(0)));
            if (session != SessionStatus.SCHEDULED) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.SESSION_NOT_SCHEDULED,
                        "Chỉ duyệt hoặc từ chối được đăng ký của phiên sắp diễn ra", List.of(),
                        Map.of("currentStatus", session));
            }
            int rows = jdbc.update("""
                    UPDATE flash_sale_items
                    SET status = ?, review_note = ?, reviewed_by = ?, reviewed_at = ?, updated_at = ?,
                        version = version + 1
                    WHERE id = ? AND status = 'PENDING'""", target.name(), note, adminId, Timestamp.from(now),
                    Timestamp.from(now), itemId);
            if (rows == 0) {
                String current = jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class,
                        itemId);
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.ITEM_ALREADY_REVIEWED,
                        "Đăng ký đã được xử lý", List.of(), Map.of("currentStatus", current));
            }
            return session;
        });
        // Đọc lại sau khi commit (không có ngữ cảnh lưu trữ cũ nào còn giữ bản trước khi UPDATE)
        FlashSaleItem updated = items.findById(itemId).orElseThrow();
        return AdminItemView.of(updated, sessionStatus);
    }
}

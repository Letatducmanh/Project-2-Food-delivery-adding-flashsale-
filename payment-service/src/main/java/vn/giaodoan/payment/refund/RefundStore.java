package vn.giaodoan.payment.refund;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Mọi câu SQL của bảng {@code refunds} (research.md D153). Không tính toán nghiệp vụ: số lần thử và trạng thái do
 * {@link RefundService} quyết định rồi truyền vào.
 */
@Component
public class RefundStore {

    /** Một lệnh hoàn {@code PENDING} đang được khóa. */
    public record Pending(long id, long paymentId, long amount, String reason, String requestId, int retryCount,
            Instant requestedAt) {
    }

    private final JdbcTemplate jdbc;

    public RefundStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Chèn lệnh {@code PENDING} chỉ khi thanh toán CHƯA TỪNG có lệnh hoàn nào; {@code ON CONFLICT} trên
     * {@code uq_refunds_active} là chốt cuối cho hai bên chèn cùng lúc. Trả mã lệnh, hoặc rỗng nếu không chèn.
     */
    public OptionalLong insertIfNoneEver(long paymentId, long amount, String reason, String requestId,
            Instant requestedAt) {
        List<Long> ids = jdbc.query("""
                INSERT INTO refunds (payment_id, amount, reason, status, vnp_request_id, retry_count, requested_at)
                SELECT ?, ?, ?, 'PENDING', ?, 0, CAST(? AS timestamptz)
                WHERE NOT EXISTS (SELECT 1 FROM refunds WHERE payment_id = ?)
                ON CONFLICT (payment_id) WHERE status IN ('PENDING', 'SUCCESS') DO NOTHING
                RETURNING id""", (rs, n) -> rs.getLong(1), paymentId, amount, reason, requestId,
                Timestamp.from(requestedAt), paymentId);
        return ids.isEmpty() ? OptionalLong.empty() : OptionalLong.of(ids.get(0));
    }

    /** Khóa lệnh còn {@code PENDING}; rỗng khi đã xong hoặc bên khác đang giữ ({@code SKIP LOCKED}). */
    public Optional<Pending> lockPending(long id) {
        return jdbc.query("""
                SELECT id, payment_id, amount, reason, vnp_request_id, retry_count, requested_at
                FROM refunds WHERE id = ? AND status = 'PENDING' FOR UPDATE SKIP LOCKED""",
                (rs, n) -> new Pending(rs.getLong("id"), rs.getLong("payment_id"), rs.getLong("amount"),
                        rs.getString("reason"), rs.getString("vnp_request_id"), rs.getInt("retry_count"),
                        rs.getTimestamp("requested_at").toInstant()),
                id).stream().findFirst();
    }

    /** Lệnh tới hạn: {@code requested_at + retry_count × interval <= now}. Không khóa; cũ nhất trước. */
    public List<Long> findDueIds(Instant now, Duration interval, int batch) {
        return jdbc.queryForList("""
                SELECT id FROM refunds
                WHERE status = 'PENDING'
                  AND requested_at + retry_count * CAST(? AS bigint) * interval '1 millisecond' <= CAST(? AS timestamptz)
                ORDER BY requested_at LIMIT ?""", Long.class, interval.toMillis(), Timestamp.from(now), batch);
    }

    public void markSuccess(long id, int retryCount, String responseCode, String transactionNo, Instant completedAt) {
        jdbc.update("""
                UPDATE refunds
                SET status = 'SUCCESS', retry_count = ?, vnp_response_code = ?, vnp_transaction_no = ?, completed_at = ?
                WHERE id = ? AND status = 'PENDING'""", retryCount, responseCode, transactionNo,
                Timestamp.from(completedAt), id);
    }

    /** Ghi một lần gọi không thành công; {@code failed} thì lệnh thành {@code FAILED} (không {@code completed_at}). */
    public void recordProgress(long id, int retryCount, String lastError, String responseCode, boolean failed) {
        jdbc.update("""
                UPDATE refunds
                SET status = ?, retry_count = ?, last_error = ?, vnp_response_code = COALESCE(?, vnp_response_code)
                WHERE id = ? AND status = 'PENDING'""", failed ? "FAILED" : "PENDING", retryCount, lastError,
                responseCode, id);
    }
}

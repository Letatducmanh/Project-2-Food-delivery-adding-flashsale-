package vn.giaodoan.payment.payment;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Đọc và ghi {@code payment_transactions} bằng JDBC (không entity mới; research.md D149, D151). Ghi kết quả thanh toán chỉ
 * đi qua {@link #complete} (gọi từ {@code PaymentResultService}); {@link #insertPending} chỉ cho việc cấp liên kết.
 */
@Component
public class PaymentTransactionStore {

    static final int MAX_TXN_REF_ATTEMPTS = 3;

    /** Một giao dịch đã đọc. */
    public record Row(long id, long paymentId, String txnRef, long amount, String status) {
    }

    private final JdbcTemplate jdbc;
    private final TxnRefGenerator generator;

    public PaymentTransactionStore(JdbcTemplate jdbc, TxnRefGenerator generator) {
        this.jdbc = jdbc;
        this.generator = generator;
    }

    /**
     * Chèn giao dịch {@code PENDING} với {@code txn_ref} mới; trùng {@code uq_payment_transactions_txn_ref} thì sinh lại, tối
     * đa {@value #MAX_TXN_REF_ATTEMPTS} lần rồi ném {@link IllegalStateException}. {@code ON CONFLICT DO NOTHING} nên một lần
     * trùng không làm hỏng giao dịch database đang chạy. Trả {@code txn_ref} đã chèn.
     */
    public String insertPending(long paymentId, String orderCode, long amount, String clientIp, Instant createdAt,
            Instant expiresAt) {
        for (int attempt = 1; attempt <= MAX_TXN_REF_ATTEMPTS; attempt++) {
            String txnRef = generator.generate(orderCode);
            int inserted = jdbc.update("""
                    INSERT INTO payment_transactions (payment_id, txn_ref, amount, status, client_ip, expires_at, created_at)
                    VALUES (?, ?, ?, 'PENDING', ?, ?, ?)
                    ON CONFLICT ON CONSTRAINT uq_payment_transactions_txn_ref DO NOTHING""", paymentId, txnRef, amount,
                    clientIp, Timestamp.from(expiresAt), Timestamp.from(createdAt));
            if (inserted == 1) {
                return txnRef;
            }
        }
        throw new IllegalStateException(
                "Không sinh được mã tham chiếu giao dịch không trùng sau " + MAX_TXN_REF_ATTEMPTS + " lần");
    }

    public Optional<Row> findByTxnRef(String txnRef) {
        return one("SELECT id, payment_id, txn_ref, amount, status FROM payment_transactions WHERE txn_ref = ?", txnRef);
    }

    /** Đọc lại theo mã dòng (sau khi đã giữ khóa dòng {@code payments}). */
    public Optional<Row> findById(long id) {
        return one("SELECT id, payment_id, txn_ref, amount, status FROM payment_transactions WHERE id = ?", id);
    }

    /** Giao dịch {@code SUCCESS} của một thanh toán, đủ dữ liệu cho lệnh hoàn tiền. */
    public record Success(String txnRef, String vnpTransactionNo, Instant createdAt) {
    }

    public Optional<Success> findSuccess(long paymentId) {
        return jdbc.query("""
                SELECT txn_ref, vnp_transaction_no, created_at FROM payment_transactions
                WHERE payment_id = ? AND status = 'SUCCESS'""",
                (rs, n) -> new Success(rs.getString("txn_ref"), rs.getString("vnp_transaction_no"),
                        rs.getTimestamp("created_at").toInstant()),
                paymentId).stream().findFirst();
    }

    /** Giao dịch {@code PENDING} đang chờ kết quả, kèm hạn của liên kết (tính năng 012, research.md D164, D179). */
    public record Pending(long id, String txnRef, long amount, Instant expiresAt) {
    }

    /**
     * Giao dịch {@code PENDING} tạo gần nhất của một thanh toán (chỉ đọc; dùng chỉ mục
     * {@code idx_payment_transactions_payment (payment_id, created_at DESC)}). Không có → rỗng.
     */
    public Optional<Pending> findLatestPending(long paymentId) {
        return jdbc.query("""
                SELECT id, txn_ref, amount, expires_at FROM payment_transactions
                WHERE payment_id = ? AND status = 'PENDING'
                ORDER BY created_at DESC, id DESC LIMIT 1""",
                (rs, n) -> new Pending(rs.getLong("id"), rs.getString("txn_ref"), rs.getLong("amount"),
                        rs.getTimestamp("expires_at").toInstant()),
                paymentId).stream().findFirst();
    }

    private Optional<Row> one(String sql, Object arg) {
        List<Row> rows = jdbc.query(sql, (rs, n) -> new Row(rs.getLong("id"), rs.getLong("payment_id"),
                rs.getString("txn_ref"), rs.getLong("amount"), rs.getString("status")), arg);
        return rows.stream().findFirst();
    }

    /** Thanh toán đã có giao dịch {@code SUCCESS} nào chưa (kiểm dưới khóa dòng {@code payments}). */
    public boolean hasSuccess(long paymentId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM payment_transactions WHERE payment_id = ? AND status = 'SUCCESS')",
                Boolean.class, paymentId));
    }

    /**
     * Đặt kết quả cho giao dịch còn {@code PENDING}: cập nhật có điều kiện theo {@code status} (FR-152). Trả {@code false}
     * nếu giao dịch không còn {@code PENDING}.
     */
    public boolean complete(long id, boolean success, String bankCode, String vnpTransactionNo, String vnpResponseCode,
            String vnpTransactionStatus, Instant payDate, Instant completedAt) {
        return jdbc.update("""
                UPDATE payment_transactions
                SET status = ?, bank_code = ?, vnp_transaction_no = ?, vnp_response_code = ?, vnp_transaction_status = ?,
                    vnp_pay_date = ?, completed_at = ?
                WHERE id = ? AND status = 'PENDING'""", success ? "SUCCESS" : "FAILED", bankCode, vnpTransactionNo,
                vnpResponseCode, vnpTransactionStatus, payDate == null ? null : Timestamp.from(payDate),
                Timestamp.from(completedAt), id) == 1;
    }
}

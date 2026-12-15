package vn.giaodoan.payment.reconcile;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Chọn giao dịch cần đối soát bằng JDBC (củng cố sau 011, việc 2). Việc chọn và việc ghi nhận "đã hỏi một lần" là MỘT câu
 * {@code UPDATE ... RETURNING} tự commit, nên khi {@link #claim} trả về thì không còn khóa dòng nào: người gọi gọi cổng ngoài mọi
 * giao dịch database. {@code FOR UPDATE SKIP LOCKED} chỉ để hai tiến trình chọn cùng lúc không lấy trùng một dòng.
 */
@Component
public class ReconcileStore {

    /** Một giao dịch được chọn; {@code attempts} đã tính cả lần này. */
    public record Candidate(long id, String txnRef, long amount, Instant createdAt, String orderCode, int attempts) {
    }

    private final JdbcTemplate jdbc;

    public ReconcileStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Lấy tối đa {@code batch} giao dịch {@code PENDING} của thanh toán {@code VNPAY} mà hạn thanh toán
     * ({@code expires_at}) cộng {@code grace} đã qua, chưa đủ {@code maxAttempts} lần, và lần hỏi trước (nếu có) cách đây ít
     * nhất {@code minGap}; tăng {@code reconcile_attempts} và đặt {@code last_reconciled_at = now} cho từng dòng. Cũ nhất
     * (hạn sớm nhất) trước.
     */
    public List<Candidate> claim(Instant now, Duration grace, Duration minGap, int maxAttempts, int batch) {
        Timestamp nowTs = Timestamp.from(now);
        List<Candidate> claimed = jdbc.query("""
                UPDATE payment_transactions t
                SET reconcile_attempts = t.reconcile_attempts + 1, last_reconciled_at = CAST(? AS timestamptz)
                FROM (SELECT x.id FROM payment_transactions x JOIN payments px ON px.id = x.payment_id
                      WHERE x.status = 'PENDING' AND px.method = 'VNPAY' AND x.reconcile_attempts < ?
                        AND x.expires_at + CAST(? AS bigint) * interval '1 millisecond' <= CAST(? AS timestamptz)
                        AND (x.last_reconciled_at IS NULL
                             OR x.last_reconciled_at + CAST(? AS bigint) * interval '1 millisecond' <= CAST(? AS timestamptz))
                      ORDER BY x.expires_at, x.id
                      LIMIT ?
                      FOR UPDATE OF x SKIP LOCKED) c, payments p
                WHERE t.id = c.id AND p.id = t.payment_id
                RETURNING t.id, t.txn_ref, t.amount, t.created_at, p.order_code, t.reconcile_attempts""",
                (rs, n) -> new Candidate(rs.getLong("id"), rs.getString("txn_ref"), rs.getLong("amount"),
                        rs.getTimestamp("created_at").toInstant(), rs.getString("order_code"),
                        rs.getInt("reconcile_attempts")),
                nowTs, maxAttempts, grace.toMillis(), nowTs, minGap.toMillis(), nowTs, batch);
        return claimed.stream().sorted(Comparator.comparingLong(Candidate::id)).toList();
    }
}

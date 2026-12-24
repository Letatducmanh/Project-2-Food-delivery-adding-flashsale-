package vn.giaodoan.flashsale.reservation;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.flashsale.config.FlashSaleProperties;

/**
 * Đọc lại lượt giữ sau khi giao dịch ghi báo lỗi (tính năng 014; FR-109; research.md D210, D211). Trong một giao dịch mới:
 * đặt {@code lock_timeout}, khóa {@code FOR SHARE} dòng suất bán rồi mới đọc lượt giữ. Giao dịch ghi khóa đúng dòng đó ở câu
 * đầu tiên và giữ tới khi commit xong, nên {@code FOR SHARE} CHỜ nó: không thấy lượt giữ sau khi lấy được khóa nghĩa là giao
 * dịch đó không còn commit được nữa. Quá giờ chờ hay bất kỳ lỗi nào là {@link Outcome#UNKNOWN}, không bao giờ là
 * {@link Outcome#ABSENT}.
 */
@Component
public class ReservationReader {

    public enum Outcome {
        PRESENT, ABSENT, UNKNOWN
    }

    /** @param reservation lượt giữ đã lưu; chỉ có khi {@code PRESENT} */
    public record ReadBack(Outcome outcome, ReservationWriter.Reservation reservation) {
    }

    private static final Logger log = LoggerFactory.getLogger(ReservationReader.class);

    private static final String LOCK_ITEM = "SELECT id FROM flash_sale_items WHERE id = ? FOR SHARE";

    private static final String FIND = """
            SELECT id, item_id, quantity, unit_price, status, expires_at, created_at
            FROM flash_sale_reservations WHERE id = ?""";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final FlashSaleProperties.Purchase.Readback settings;

    public ReservationReader(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
            FlashSaleProperties properties) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.settings = properties.purchase().readback();
    }

    /** Không bao giờ ném ngoại lệ; thử lại theo {@code readback.attempts} và {@code readback.backoff} khi chưa đọc được. */
    public ReadBack read(long itemId, UUID reservationId) {
        for (int attempt = 1; attempt <= settings.attempts(); attempt++) {
            if (attempt > 1 && !pause()) {
                break;
            }
            try {
                return transactions.execute(transaction -> readInTransaction(itemId, reservationId));
            } catch (RuntimeException ex) {
                log.debug("Đọc lại lượt giữ lần {} không được (món {}, mã giữ chỗ {}): {}", attempt, itemId,
                        reservationId, ex.getClass().getSimpleName());
            }
        }
        return new ReadBack(Outcome.UNKNOWN, null);
    }

    private ReadBack readInTransaction(long itemId, UUID reservationId) {
        // set_config(..., true) như SET LOCAL: hết giao dịch là hết. "0ms" nghĩa là chờ vô hạn nên tối thiểu 1 ms
        jdbc.queryForObject("SELECT set_config('lock_timeout', ?, true)", String.class,
                Math.max(1, settings.lockTimeout().toMillis()) + "ms");
        jdbc.queryForList(LOCK_ITEM, Long.class, itemId);
        // câu lệnh MỚI sau khi có khóa: ở READ COMMITTED thấy được kết quả commit của giao dịch vừa chờ
        List<ReservationWriter.Reservation> found = jdbc.query(FIND,
                (row, index) -> new ReservationWriter.Reservation(row.getObject("id", UUID.class),
                        row.getLong("item_id"), row.getInt("quantity"), row.getLong("unit_price"),
                        row.getString("status"), row.getObject("expires_at", OffsetDateTime.class).toInstant(),
                        row.getObject("created_at", OffsetDateTime.class).toInstant()),
                reservationId);
        return found.isEmpty() ? new ReadBack(Outcome.ABSENT, null) : new ReadBack(Outcome.PRESENT, found.get(0));
    }

    private boolean pause() {
        try {
            Thread.sleep(settings.backoff());
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}

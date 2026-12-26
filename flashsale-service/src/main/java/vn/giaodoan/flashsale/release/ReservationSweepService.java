package vn.giaodoan.flashsale.release;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import vn.giaodoan.flashsale.config.ReservationSweepProperties;
import vn.giaodoan.flashsale.orderevent.ReservationTransitions;

/**
 * Job dự phòng cho lượt giữ quá hạn (tính năng 015; research.md D237; FR-206 đến FR-209). Mỗi trang: đọc lượt
 * {@code RESERVED} đã quá hạn cộng ân hạn, hỏi order-service một lần NGOÀI giao dịch, rồi xử lý từng lượt trong một giao
 * dịch riêng. Không biết chắc thì không đổi gì.
 *
 * <p>Lỗi của riêng một lượt không chặn lượt khác: trang sau bắt đầu sau phần tử cuối của trang trước, kể cả lượt còn
 * {@code RESERVED}. Redis hoặc cơ sở dữ liệu không dùng được thì dừng cả lượt chạy.
 */
@Component
public class ReservationSweepService {

    private static final Logger log = LoggerFactory.getLogger(ReservationSweepService.class);

    private static final String PAGE = """
            SELECT id, expires_at FROM flash_sale_reservations
            WHERE status = 'RESERVED' AND expires_at <= ? AND (expires_at, id) > (?, ?)
            ORDER BY expires_at, id
            LIMIT ?""";

    private record Due(UUID id, OffsetDateTime expiresAt) {
    }

    private static final Due BEFORE_FIRST = new Due(new UUID(0, 0), Instant.EPOCH.atOffset(ZoneOffset.UTC));

    private final JdbcTemplate jdbc;
    private final OrderLookup lookup;
    private final ReservationTransitions transitions;
    private final ReservationReleaser releaser;
    private final ReservationSweepProperties properties;
    private final TransactionTemplate transaction;

    ReservationSweepService(JdbcTemplate jdbc, OrderLookup lookup, ReservationTransitions transitions,
            ReservationReleaser releaser, ReservationSweepProperties properties,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.lookup = lookup;
        this.transitions = transitions;
        this.releaser = releaser;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Một lượt chạy: đi hết các lượt giữ đến hạn tại {@code now}, hoặc dừng khi phụ thuộc không dùng được. */
    public void runOnce(Instant now) {
        OffsetDateTime due = now.minus(properties.grace()).atOffset(ZoneOffset.UTC);
        Due after = BEFORE_FIRST;
        while (true) {
            List<Due> page = jdbc.query(PAGE,
                    (row, index) -> new Due(row.getObject("id", UUID.class),
                            row.getObject("expires_at", OffsetDateTime.class)),
                    due, after.expiresAt(), after.id(), properties.batchSize());
            if (page.isEmpty()) {
                return;
            }
            OrderLookup.Answers answers = lookup.lookup(page.stream().map(Due::id).toList());
            // Câu trả lời đã có của trang này được dùng hết rồi mới xét cờ reached
            for (Due reservation : page) {
                if (!apply(reservation.id(), answers.byId().get(reservation.id()), now)) {
                    return;
                }
            }
            if (!answers.reached() || page.size() < properties.batchSize()) {
                return;
            }
            after = page.getLast();
        }
    }

    /** @return {@code false} nếu phải dừng cả lượt chạy */
    private boolean apply(UUID reservationId, OrderAnswer answer, Instant now) {
        if (answer.state() == OrderAnswer.State.UNKNOWN) {
            return true;
        }
        // Kết nối đứt giữa giao dịch thì lỗi của rollback thay mất lỗi gốc, nên phải giữ lỗi gốc để phân loại
        AtomicReference<RuntimeException> original = new AtomicReference<>();
        try {
            transaction.executeWithoutResult(status -> {
                try {
                    change(reservationId, answer, now);
                } catch (RuntimeException ex) {
                    original.set(ex);
                    throw ex;
                }
            });
            return true;
        } catch (RuntimeException thrown) {
            RuntimeException failure = original.get() == null ? thrown : original.get();
            if (failure instanceof DependencyUnavailableException) {
                log.warn("Dừng lượt quét lượt giữ quá hạn: {}", failure.getMessage());
                return false;
            }
            if (DependencyFailureClassifier.isDatabaseUnavailable(failure)
                    || DependencyFailureClassifier.isDatabaseUnavailable(thrown)) {
                log.warn("Dừng lượt quét lượt giữ quá hạn: cơ sở dữ liệu không dùng được, reservationId={} ({})",
                        reservationId, failure.getClass().getSimpleName());
                return false;
            }
            log.warn("Không xử lý được lượt giữ quá hạn, nhịp sau thử lại: reservationId={} ({}, SQLState={})",
                    reservationId, failure.getClass().getSimpleName(), sqlState(failure));
            return true;
        }
    }

    private void change(UUID reservationId, OrderAnswer answer, Instant now) {
        switch (answer.state()) {
            case NOT_FOUND -> releaser.releaseWithoutOrder(reservationId, now);
            case CANCELLED -> releaser.releaseCancelledFoundBySweep(reservationId, answer.orderId(),
                    answer.cancelReason(), now);
            case ACTIVE -> {
                if (!transitions.toOrdered(reservationId, answer.orderId(), now)) {
                    explainNotBound(reservationId, answer.orderId());
                }
            }
            case COMPLETED -> {
                if (!transitions.toCompleted(reservationId, answer.orderId(), now)) {
                    explainNotBound(reservationId, answer.orderId());
                }
            }
            case UNKNOWN -> {
            }
        }
    }

    /** Sự kiện của chính đơn đó tới trước là chuyện bình thường; chỉ báo khi lượt giữ không mang mã đơn này. */
    private void explainNotBound(UUID reservationId, long orderId) {
        Optional<ReservationTransitions.Current> current = transitions.current(reservationId);
        Long bound = current.map(ReservationTransitions.Current::orderId).orElse(null);
        if (bound == null || bound != orderId) {
            log.warn("Không gắn được đơn vào lượt giữ: reservationId={}, trạng thái={}, mã đơn đang gắn={}, "
                    + "mã đơn order-service trả={}", reservationId,
                    current.map(ReservationTransitions.Current::status).orElse("không còn"), bound, orderId);
        }
    }

    private static String sqlState(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}

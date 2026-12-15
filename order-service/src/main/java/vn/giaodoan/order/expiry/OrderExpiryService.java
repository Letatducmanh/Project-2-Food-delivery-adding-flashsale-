package vn.giaodoan.order.expiry;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import vn.giaodoan.order.config.ExpiryProperties;
import vn.giaodoan.order.order.OrderSystemTransitionService;
import vn.giaodoan.order.order.OrderSystemTransitionService.Outcome;
import vn.giaodoan.order.order.SystemAction;

/**
 * Hủy đơn quá hạn (tính năng 011, research.md D157; spec FR-301–FR-307, SC-006, SC-007). Lớp nghiệp vụ thuần: bộ lập lịch
 * ({@link OrderExpiryScheduler}) và test cùng gọi {@link #runOnce(Instant)}.
 *
 * <p>Mỗi lượt xử lý tối đa {@code batch-size} đơn CHO MỖI loại: đơn {@code PENDING_PAYMENT} có
 * {@code payment_deadline + G <= now} (hủy {@code PAYMENT_TIMEOUT}, G = ân hạn từ cấu hình) và đơn
 * {@code PENDING_CONFIRMATION} có {@code confirm_deadline <= now} (hủy {@code CONFIRMATION_TIMEOUT}, KHÔNG ân hạn). Hạn
 * là hạn đã lưu trên đơn; {@code now} là tham số, không phải {@code now()} của PostgreSQL.
 *
 * <p>MỖI ĐƠN MỘT GIAO DỊCH ({@link TransactionTemplate}): chọn MỘT dòng sớm nhất {@code FOR UPDATE SKIP LOCKED} (bỏ qua dòng
 * đang bị bản khác khóa, không chờ; FR-304) rồi hủy bằng {@link OrderSystemTransitionService} trong cùng giao dịch (cập
 * nhật có điều kiện, lịch sử {@code SYSTEM}, {@code OrderCancelled}). Đơn lỗi rollback riêng, vào {@code failedIds} của lượt
 * và bị loại khỏi các lần chọn sau trong lượt; các đơn khác vẫn hủy (FR-305). Đơn lỗi KHÔNG tính vào {@code batch-size}:
 * nếu tính, một nhóm đơn lỗi vĩnh viễn (hạn sớm nhất, luôn được chọn trước) sẽ chiếm hết lô và bỏ đói các đơn còn lại;
 * vòng lặp vẫn hữu hạn vì mỗi đơn lỗi hoặc bị bỏ qua chỉ được thử một lần mỗi lượt.
 */
@Service
public class OrderExpiryService {

    private static final Logger log = LoggerFactory.getLogger(OrderExpiryService.class);

    /**
     * Kết quả một lượt.
     *
     * @param paymentTimeout      số đơn đã hủy {@code PAYMENT_TIMEOUT}
     * @param confirmationTimeout số đơn đã hủy {@code CONFIRMATION_TIMEOUT}
     * @param failedIds           mã đơn lỗi trong lượt (đã rollback, lượt sau thử lại)
     */
    public record Summary(int paymentTimeout, int confirmationTimeout, List<Long> failedIds) {

        public Summary {
            failedIds = List.copyOf(failedIds);
        }

        public int cancelled() {
            return paymentTimeout + confirmationTimeout;
        }
    }

    /** Một loại đơn quá hạn: câu chọn một dòng (cùng hình dạng với D157, kiểm {@code EXPLAIN} ở T103) và bước hệ thống. */
    private enum Kind {
        PAYMENT(SystemAction.PAYMENT_TIMEOUT,
                "SELECT id, order_code FROM orders WHERE status = 'PENDING_PAYMENT' AND payment_deadline <= ?"
                        + " AND id <> ALL(?) ORDER BY payment_deadline LIMIT 1 FOR UPDATE SKIP LOCKED"),
        CONFIRMATION(SystemAction.CONFIRMATION_TIMEOUT,
                "SELECT id, order_code FROM orders WHERE status = 'PENDING_CONFIRMATION' AND confirm_deadline <= ?"
                        + " AND id <> ALL(?) ORDER BY confirm_deadline LIMIT 1 FOR UPDATE SKIP LOCKED");

        final SystemAction action;
        final String selectSql;

        Kind(SystemAction action, String selectSql) {
            this.action = action;
            this.selectSql = selectSql;
        }
    }

    private record Candidate(long id, String code) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final OrderSystemTransitionService transitions;
    private final ExpiryProperties properties;

    OrderExpiryService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
            OrderSystemTransitionService transitions, ExpiryProperties properties) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transitions = transitions;
        this.properties = properties;
    }

    /** Một lượt quét tại thời điểm {@code now}: hủy tối đa {@code batch-size} đơn mỗi loại. */
    public Summary runOnce(Instant now) {
        List<Long> failedIds = new ArrayList<>();
        int payment = sweep(Kind.PAYMENT, now.minus(properties.paymentGrace()), now, failedIds);
        int confirmation = sweep(Kind.CONFIRMATION, now, now, failedIds);
        Summary summary = new Summary(payment, confirmation, failedIds);
        if (summary.cancelled() > 0 || !failedIds.isEmpty()) {
            log.info("Hủy đơn quá hạn: PAYMENT_TIMEOUT={}, CONFIRMATION_TIMEOUT={}, lỗi={}", payment, confirmation,
                    failedIds.size());
        } else {
            log.debug("Hủy đơn quá hạn: không có đơn nào quá hạn lúc {}", now);
        }
        return summary;
    }

    private int sweep(Kind kind, Instant threshold, Instant now, List<Long> failedIds) {
        List<Long> excluded = new ArrayList<>();
        int cancelled = 0;
        while (cancelled < properties.batchSize()) {
            Candidate[] picked = new Candidate[1];
            Outcome outcome;
            try {
                outcome = transaction.execute(status -> cancelNext(kind, threshold, excluded, picked));
            } catch (RuntimeException e) {
                if (picked[0] == null) {
                    // lỗi trước khi chọn được dòng (database, giao dịch): không có đơn để loại, dừng loại này của lượt
                    log.warn("Hủy đơn quá hạn {}: không chọn được đơn: {}", kind.action, describe(e), sanitized(e));
                    break;
                }
                excluded.add(picked[0].id());
                failedIds.add(picked[0].id());
                log.warn("Hủy đơn quá hạn {} lỗi, đã rollback: đơn {} (mã {}): {}", kind.action, picked[0].id(),
                        picked[0].code(), describe(e), sanitized(e));
                continue;
            }
            if (outcome == null) {
                break;
            }
            if (outcome == Outcome.APPLIED) {
                cancelled++;
            } else {
                // đã khóa dòng mà bước không áp dụng được: loại khỏi lượt để vòng lặp không quay lại mãi một đơn
                excluded.add(picked[0].id());
                log.warn("Hủy đơn quá hạn {}: bỏ qua đơn {} (mã {}), kết quả {}", kind.action, picked[0].id(),
                        picked[0].code(), outcome);
            }
        }
        return cancelled;
    }

    /** Trong giao dịch của MỘT đơn: chọn một dòng và hủy; {@code null} khi không còn đơn nào chọn được. */
    private Outcome cancelNext(Kind kind, Instant threshold, List<Long> excluded, Candidate[] picked) {
        List<Candidate> rows = jdbc.query(connection -> {
            var statement = connection.prepareStatement(kind.selectSql);
            statement.setObject(1, OffsetDateTime.ofInstant(threshold, ZoneOffset.UTC));
            statement.setArray(2, connection.createArrayOf("bigint", excluded.toArray()));
            return statement;
        }, (rs, rowNum) -> new Candidate(rs.getLong(1), rs.getString(2)));
        if (rows.isEmpty()) {
            return null;
        }
        picked[0] = rows.get(0);
        return transitions.apply(kind.action, picked[0].id(), null);
    }

    // ------------------------------------------------------------------ nhật ký không lộ dữ liệu cá nhân

    /**
     * Lỗi PostgreSQL có thể chứa nguyên dòng bị từ chối ({@code Failing row contains (...)}) gồm tên, điện thoại, địa chỉ
     * người nhận: bỏ phần đó khỏi mọi thông điệp trước khi ghi nhật ký.
     */
    private static String redact(String message) {
        return message == null ? "" : message.replaceAll("(?i)Failing row contains[^\\n]*", "Failing row contains [đã ẩn]");
    }

    private static String describe(Throwable e) {
        StringBuilder text = new StringBuilder();
        int depth = 0;
        for (Throwable t = e; t != null && depth < 10; t = t.getCause(), depth++) {
            if (depth > 0) {
                text.append(" <- ");
            }
            text.append(t.getClass().getSimpleName()).append(": ").append(redact(t.getMessage()).replace('\n', ' '));
        }
        return text.toString();
    }

    /** Bản sao của lỗi (cả chuỗi nguyên nhân, cả dấu vết ngăn xếp) với thông điệp đã bỏ dữ liệu cá nhân, để gắn vào log. */
    private static Throwable sanitized(Throwable e) {
        return sanitized(e, 0);
    }

    private static Throwable sanitized(Throwable e, int depth) {
        Throwable cause = e.getCause() != null && depth < 10 ? sanitized(e.getCause(), depth + 1) : null;
        RuntimeException copy = new RuntimeException(e.getClass().getName() + ": " + redact(e.getMessage()), cause);
        copy.setStackTrace(e.getStackTrace());
        return copy;
    }
}

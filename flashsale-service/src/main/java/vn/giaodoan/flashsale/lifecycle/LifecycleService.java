package vn.giaodoan.flashsale.lifecycle;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.outbox.FlashSaleEventWriter;
import vn.giaodoan.flashsale.redis.SessionKeyInvalidator;
import vn.giaodoan.flashsale.session.FlashSaleSession;
import vn.giaodoan.flashsale.session.FlashSaleSessionRepository;
import vn.giaodoan.flashsale.session.SessionStatus;

/**
 * Vòng đời của phiên: nạp trước, mở, đóng, đóng bù, dọn khóa mồ côi (UC39, UC39.1; FR-301–FR-307, FR-313–FR-316; research.md
 * D190–D192, D196–D199). {@link #runOnce(Instant)} là MỘT lượt gồm năm bước theo thứ tự, mỗi bước chọn tối đa
 * {@code batch-size} phiên ({@code ORDER BY start_at}), mỗi phiên xử lý trong {@code try} riêng nên lỗi một phiên không dừng
 * lượt. Giờ chỉ lấy từ đối số {@code now} (không từ {@code now()} của database), nên test điều khiển ngưỡng chính xác.
 *
 * <p><b>Hai bản service</b> không dùng khóa dòng: mọi chuyển trạng thái là {@code UPDATE} có điều kiện (trạng thái, số phiên
 * bản, giờ); đúng một bản nhận 1 dòng và chỉ bản đó ghi outbox; bản kia nhận 0 dòng và bỏ qua im lặng. Nạp Redis idempotent
 * nên cả hai bản cùng nạp cũng không hại (D192).
 *
 * <p><b>Giao dịch mở phiên</b> (D196): (1) {@code UPDATE} có điều kiện, 0 dòng thì thoát im lặng; (2) ghi outbox bằng
 * {@link FlashSaleEventWriter}; (3) kiểm lại tập đăng ký {@code APPROVED}: có mã mới ngoài tập đã nạp hoặc đã bỏ qua thì
 * {@link StaleLoadException} và rollback CẢ {@code UPDATE} LẪN outbox. Việc nạp (Feign, Redis) nằm NGOÀI giao dịch.
 */
@Service
public class LifecycleService {

    private static final Logger log = LoggerFactory.getLogger(LifecycleService.class);

    private final FlashSaleSessionRepository sessions;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SessionLoader loader;
    private final FlashSaleEventWriter eventWriter;
    private final SessionKeyInvalidator invalidator;
    private final LifecycleHook hook;
    private final FlashSaleProperties properties;

    public LifecycleService(FlashSaleSessionRepository sessions, JdbcTemplate jdbc, TransactionTemplate tx,
            SessionLoader loader, FlashSaleEventWriter eventWriter, SessionKeyInvalidator invalidator,
            LifecycleHook hook, FlashSaleProperties properties) {
        this.sessions = sessions;
        this.jdbc = jdbc;
        this.tx = tx;
        this.loader = loader;
        this.eventWriter = eventWriter;
        this.invalidator = invalidator;
        this.hook = hook;
        this.properties = properties;
    }

    /** Mức của một lượt: các bộ đếm và danh sách phiên lỗi. */
    private static final class Counters {
        int loaded;
        int opened;
        int closed;
        int lapsed;
        int cleaned;
        int stale;
        final List<Long> failed = new ArrayList<>();

        LifecycleSummary summary() {
            return new LifecycleSummary(loaded, opened, closed, lapsed, cleaned, stale, failed);
        }
    }

    /**
     * Một lượt quét tại thời điểm {@code now}. Năm bước theo thứ tự (D191): (1) đóng {@code ACTIVE} hết giờ; (2) đóng bù
     * {@code SCHEDULED} quá giờ kết thúc; (3) mở {@code SCHEDULED} trong khung giờ (nạp rồi mở); (4) nạp trước phiên sắp tới
     * trong cửa sổ nạp; (5) dọn khóa mồ côi của phiên {@code CANCELLED}. Không ném lỗi của từng phiên ra ngoài.
     */
    public LifecycleSummary runOnce(Instant now) {
        Counters counters = new Counters();
        int batch = properties.lifecycle().batchSize();
        Timestamp nowTs = Timestamp.from(now);

        for (long id : ids("""
                SELECT id FROM flash_sale_sessions WHERE status = 'ACTIVE' AND end_at <= ? ORDER BY start_at LIMIT ?""",
                nowTs, batch)) {
            guarded(id, counters, () -> {
                if (closeActive(id, now)) {
                    counters.closed++;
                }
            });
        }
        for (long id : ids("""
                SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' AND end_at <= ? ORDER BY start_at LIMIT ?""",
                nowTs, batch)) {
            guarded(id, counters, () -> {
                if (closeLapsed(id, now)) {
                    counters.lapsed++;
                }
            });
        }
        for (long id : ids("""
                SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' AND start_at <= ? AND end_at > ?
                ORDER BY start_at LIMIT ?""", nowTs, nowTs, batch)) {
            guarded(id, counters, () -> {
                switch (open(id, now)) {
                    case OPENED -> counters.opened++;
                    case STALE -> counters.stale++;
                    case SKIPPED -> { }
                }
            });
        }
        Timestamp windowEnd = Timestamp.from(now.plus(properties.lifecycle().preloadWindow()));
        for (long id : ids("""
                SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' AND start_at > ? AND start_at <= ?
                ORDER BY start_at LIMIT ?""", nowTs, windowEnd, batch)) {
            guarded(id, counters, () -> {
                FlashSaleSession session = sessions.findById(id).orElse(null);
                if (session != null && session.getStatus() == SessionStatus.SCHEDULED
                        && loader.load(session, now).written() > 0) {
                    counters.loaded++;
                }
            });
        }
        for (long id : ids("""
                SELECT id FROM flash_sale_sessions WHERE status = 'CANCELLED' AND end_at > ? ORDER BY end_at LIMIT ?""",
                nowTs, batch)) {
            guarded(id, counters, () -> {
                if (invalidator.invalidate(id) > 0) {
                    counters.cleaned++;
                }
            });
        }

        LifecycleSummary summary = counters.summary();
        if (summary.hadWork()) {
            log.info("Lượt quét phiên: nạp trước {}, mở {}, đóng {}, đóng bù {}, dọn khóa mồ côi {}, hoãn mở {}, lỗi {}"
                    + " (phiên {})", summary.loaded(), summary.opened(), summary.closed(), summary.lapsed(),
                    summary.cleaned(), summary.stale(), summary.failedSessionIds().size(), summary.failedSessionIds());
        } else {
            log.debug("Lượt quét phiên không có việc");
        }
        return summary;
    }

    /** Chạy xử lý của một phiên; lỗi của riêng phiên đó chỉ được ghi nhận, không dừng lượt (FR-306). */
    private void guarded(long sessionId, Counters counters, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException ex) {
            counters.failed.add(sessionId);
            // Chỉ tên lớp ngoại lệ: thông điệp của database hay Redis có thể chứa dữ liệu của yêu cầu
            log.warn("Phiên {} lỗi trong lượt quét ({}); các phiên khác vẫn được xử lý, lượt sau làm lại", sessionId,
                    ex.getClass().getSimpleName());
        }
    }

    private List<Long> ids(String sql, Object... args) {
        return jdbc.queryForList(sql, Long.class, args);
    }

    // ---------------------------------------------------------------- đóng

    /** {@code ACTIVE → ENDED} khi {@code end_at <= now}; {@code true} nếu bản này thắng (1 dòng). */
    private boolean closeActive(long sessionId, Instant now) {
        return jdbc.update("""
                UPDATE flash_sale_sessions SET status = 'ENDED', version = version + 1, updated_at = ?
                WHERE id = ? AND status = 'ACTIVE' AND end_at <= ?""", Timestamp.from(now), sessionId,
                Timestamp.from(now)) == 1;
    }

    /**
     * Đóng bù: {@code SCHEDULED → ENDED} khi đã qua {@code end_at} mà chưa từng mở. KHÔNG nạp, KHÔNG ghi outbox, KHÔNG đụng
     * Redis. Có điều kiện {@code version} vì Admin có thể đang sửa phiên đúng lúc.
     */
    private boolean closeLapsed(long sessionId, Instant now) {
        FlashSaleSession session = sessions.findById(sessionId).orElse(null);
        if (session == null || session.getStatus() != SessionStatus.SCHEDULED) {
            return false;
        }
        return jdbc.update("""
                UPDATE flash_sale_sessions SET status = 'ENDED', version = version + 1, updated_at = ?
                WHERE id = ? AND status = 'SCHEDULED' AND version = ? AND end_at <= ?""", Timestamp.from(now), sessionId,
                session.getVersion(), Timestamp.from(now)) == 1;
    }

    // ---------------------------------------------------------------- mở

    private enum OpenOutcome { OPENED, SKIPPED, STALE }

    /**
     * Nạp rồi mở một phiên {@code SCHEDULED} đã tới giờ (kể cả mở muộn). Nạp lỗi (Redis, restaurant-service) thì
     * {@link LoadFailedException} nổi lên cho {@link #guarded}: phiên giữ {@code SCHEDULED}, lượt sau làm lại (FR-304).
     */
    private OpenOutcome open(long sessionId, Instant now) {
        FlashSaleSession session = sessions.findById(sessionId).orElse(null);
        if (session == null || session.getStatus() != SessionStatus.SCHEDULED) {
            return OpenOutcome.SKIPPED;
        }
        int version = session.getVersion();
        LoadResult loaded = loader.load(session, now);
        hook.afterLoad(sessionId);

        Timestamp nowTs = Timestamp.from(now);
        try {
            Boolean opened = tx.execute(status -> {
                // (1) UPDATE có điều kiện: 0 dòng nghĩa là bản khác (hoặc Admin) đã đổi phiên, thoát im lặng
                int rows = jdbc.update("""
                        UPDATE flash_sale_sessions SET status = 'ACTIVE', version = version + 1, updated_at = ?
                        WHERE id = ? AND status = 'SCHEDULED' AND version = ? AND start_at <= ? AND end_at > ?""", nowTs,
                        sessionId, version, nowTs, nowTs);
                if (rows == 0) {
                    return false;
                }
                // (2) ghi outbox cùng giao dịch (MANDATORY)
                eventWriter.writeSessionStarted(session, loaded.loadedItemIds().size(), now);
                // (3) kiểm lại: đăng ký APPROVED mới lọt vào giữa nạp và mở thì rollback cả (1) lẫn (2)
                Set<Long> approvedNow = new HashSet<>(jdbc.queryForList(
                        "SELECT id FROM flash_sale_items WHERE session_id = ? AND status = 'APPROVED'", Long.class,
                        sessionId));
                approvedNow.removeAll(loaded.loadedItemIds());
                approvedNow.removeAll(loaded.skippedItemIds());
                if (!approvedNow.isEmpty()) {
                    throw new StaleLoadException(sessionId, approvedNow.size());
                }
                return true;
            });
            return Boolean.TRUE.equals(opened) ? OpenOutcome.OPENED : OpenOutcome.SKIPPED;
        } catch (StaleLoadException ex) {
            log.info("{}; hoãn mở sang lượt sau để nạp món mới", ex.getMessage());
            return OpenOutcome.STALE;
        }
    }
}

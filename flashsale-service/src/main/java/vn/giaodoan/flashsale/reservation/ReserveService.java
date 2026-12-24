package vn.giaodoan.flashsale.reservation;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.redis.FlashSaleScripts;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Giữ suất (UC16; tính năng 014; FR-101 đến FR-116): kiểm dữ liệu, rồi script {@code RESERVE} trừ suất nguyên tử ở Redis,
 * rồi giao dịch ghi của {@link ReservationWriter}. Không gọi service nào khác (FR-112).
 *
 * <p>Giao dịch ghi báo lỗi sau khi Redis đã trừ suất (FR-109; research.md D210): không mở được giao dịch thì hoàn tác ngay;
 * MỌI ngoại lệ khác thì đọc lại lượt giữ theo mã giữ chỗ ({@link ReservationReader}). Có thì trả thành công; chắc chắn
 * không có thì hoàn tác Redis rồi trả lỗi theo nguyên nhân; không đọc được thì giữ nguyên Redis và trả {@code 503} (có thể
 * kẹt một suất, không bao giờ bán vượt).
 *
 * <p>Nhật ký chỉ có mã món, mã khách dạng số, số lượng, mã giữ chỗ, tên ràng buộc và tên lớp ngoại lệ: không dữ liệu nhận
 * hàng, không thông báo của ngoại lệ (thông báo của PostgreSQL chứa nội dung dòng; FR-113).
 */
@Service
public class ReserveService {

    private static final Logger log = LoggerFactory.getLogger(ReserveService.class);

    private static final long OK = 0;
    private static final long NO_ITEM = 1;
    private static final long NOT_STARTED = 2;
    private static final long ENDED = 3;
    private static final long WITHDRAWN = 4;
    private static final long LIMIT = 5;
    private static final long ALREADY = 6;
    private static final long SOLD_OUT = 7;

    private static final String ONE_PER_CUSTOMER = "uq_flash_sale_reservations_one_per_customer";
    private static final String NO_OVERSELL = "ck_flash_sale_items_no_oversell";

    private final PurchaseValidator validator;
    private final StringRedisTemplate redis;
    private final ReservationWriter writer;
    private final ReservationReader reader;
    private final ReservationLookup lookup;
    private final JdbcTemplate jdbc;
    private final FlashSaleProperties properties;
    private final Clock clock;
    private final Bulkhead bulkhead;

    public ReserveService(PurchaseValidator validator, StringRedisTemplate redis, ReservationWriter writer,
            ReservationReader reader, ReservationLookup lookup, JdbcTemplate jdbc, FlashSaleProperties properties, Clock clock,
            Bulkhead purchaseBulkhead) {
        this.validator = validator;
        this.redis = redis;
        this.writer = writer;
        this.reader = reader;
        this.lookup = lookup;
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
        this.bulkhead = purchaseBulkhead;
    }

    /**
     * @param customerId mã khách do Gateway gắn ({@code X-User-Id})
     * @param body       thân yêu cầu nguyên văn
     * @throws ApiException dữ liệu sai, bị từ chối, chưa giữ được suất, hoặc đang quá tải
     */
    public ReservationWriter.Reservation purchase(long customerId, String body) {
        // bao TOÀN BỘ đường mua (D218); hết chỗ thì từ chối ngay, chưa kiểm gì và chưa chạm Redis
        try {
            return bulkhead.executeSupplier(() -> handle(customerId, body));
        } catch (BulkheadFullException ex) {
            throw ReservationWriter.refusal(ErrorCode.PURCHASE_BUSY);
        }
    }

    private ReservationWriter.Reservation handle(long customerId, String body) {
        PurchaseRequest request = validator.validate(body);
        // một giờ duy nhất cho cả yêu cầu, chính xác tới mili giây (Lua, created_at, expires_at, sự kiện)
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        // sinh trước mọi lời gọi: cảnh báo đối soát luôn có mã này, và còn đọc lại được khi giao dịch báo lỗi
        UUID reservationId = UUID.randomUUID();
        takeFromRedis(customerId, request, reservationId, now);
        try {
            return writer.write(customerId, request, reservationId, now);
        } catch (ReservationWriter.NotStartedException ex) {
            giveBackToRedis(customerId, request, reservationId);
            warn("không mở được giao dịch, đã hoàn tác Redis", customerId, request, reservationId, ex.getCause());
            throw ReservationWriter.refusal(ErrorCode.RESERVATION_UNAVAILABLE);
        } catch (RuntimeException ex) {
            return settleFailedWrite(customerId, request, reservationId, ex);
        }
    }

    /**
     * Giao dịch đã bắt đầu rồi báo lỗi: chưa biết đã commit hay chưa nên đọc lại trước khi động tới Redis (D210).
     *
     * @return lượt giữ đã lưu, nếu giao dịch thật ra đã commit
     * @throws ApiException mọi trường hợp còn lại
     */
    private ReservationWriter.Reservation settleFailedWrite(long customerId, PurchaseRequest request,
            UUID reservationId, RuntimeException failure) {
        ReservationReader.ReadBack found = reader.read(request.itemId(), reservationId);
        switch (found.outcome()) {
            case PRESENT -> {
                log.warn("Giao dịch báo lỗi nhưng lượt giữ đã lưu, trả thành công (món {}, khách {}, số lượng {}, "
                        + "mã giữ chỗ {}, {})", request.itemId(), customerId, request.quantity(), reservationId,
                        failure.getClass().getSimpleName());
                return found.reservation();
            }
            case UNKNOWN -> {
                warn("giao dịch báo lỗi và không đọc lại được lượt giữ, giữ nguyên Redis", customerId, request,
                        reservationId, failure);
                throw ReservationWriter.refusal(ErrorCode.RESERVATION_UNAVAILABLE);
            }
            case ABSENT -> {
                giveBackToRedis(customerId, request, reservationId);
                throw causeOf(customerId, request, reservationId, failure);
            }
        }
        throw new IllegalStateException("Kết quả đọc lại lạ: " + found.outcome());
    }

    /** Lỗi trả cho khách sau khi đã hoàn tác Redis, theo nguyên nhân gốc. */
    private ApiException causeOf(long customerId, PurchaseRequest request, UUID reservationId,
            RuntimeException failure) {
        if (failure instanceof ApiException refusal) {
            return refusal;
        }
        String constraint = violatedConstraint(failure);
        if (ONE_PER_CUSTOMER.equals(constraint)) {
            log.warn("Cơ sở dữ liệu từ chối theo {} dù Redis cho qua (món {}, khách {})", constraint, request.itemId(),
                    customerId);
            return alreadyReserved(request.itemId(), customerId);
        }
        if (NO_OVERSELL.equals(constraint)) {
            log.warn("Cơ sở dữ liệu từ chối theo {} dù Redis cho qua (món {}, khách {})", constraint, request.itemId(),
                    customerId);
            return ReservationWriter.refusal(ErrorCode.SOLD_OUT);
        }
        warn("ghi cơ sở dữ liệu lỗi, chắc chắn không có lượt giữ, đã hoàn tác Redis", customerId, request,
                reservationId, failure);
        return ReservationWriter.refusal(ErrorCode.RESERVATION_UNAVAILABLE);
    }

    /** Tên ràng buộc bị vi phạm (23505 hoặc 23514), hoặc {@code null}. Thông báo chỉ được so, không bao giờ ghi ra. */
    private static String violatedConstraint(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getMessage() != null) {
                if ("23505".equals(sql.getSQLState()) && sql.getMessage().contains(ONE_PER_CUSTOMER)) {
                    return ONE_PER_CUSTOMER;
                }
                if ("23514".equals(sql.getSQLState()) && sql.getMessage().contains(NO_OVERSELL)) {
                    return NO_OVERSELL;
                }
            }
        }
        return null;
    }

    /**
     * Trừ suất ở Redis; trả về bình thường nghĩa là đã trừ. Script từ chối thì Redis không đổi. Redis lỗi thì không ghi gì
     * vào cơ sở dữ liệu; lệnh có thể đã chạy mà mất phản hồi thì cảnh báo để đối soát (FR-117, A10), không tự dọn.
     */
    private void takeFromRedis(long customerId, PurchaseRequest request, UUID reservationId, Instant now) {
        long itemId = request.itemId();
        Long outcome;
        try {
            outcome = redis.execute(FlashSaleScripts.RESERVE,
                    List.of(FlashSaleKeys.item(itemId), FlashSaleKeys.stock(itemId), FlashSaleKeys.buyers(itemId)),
                    Integer.toString(request.quantity()), Long.toString(customerId),
                    Long.toString(now.toEpochMilli()),
                    Long.toString(properties.lifecycle().keyTtlAfterEnd().toMillis()));
        } catch (DataAccessException ex) {
            if (mayHaveRun(ex)) {
                warn("Redis lỗi, lệnh giữ suất có thể đã chạy", customerId, request, reservationId, ex);
            } else {
                log.debug("Chưa nối được Redis, lệnh giữ suất chưa chạy (món {}): {}", itemId,
                        ex.getClass().getSimpleName());
            }
            throw ReservationWriter.refusal(ErrorCode.RESERVATION_UNAVAILABLE);
        }
        long code = outcome == null ? -1 : outcome;
        if (code == OK) {
            return;
        }
        if (code == NO_ITEM) {
            warnIfKeysLost(itemId);
            throw ReservationWriter.refusal(ErrorCode.ITEM_NOT_FOUND);
        }
        if (code == ALREADY) {
            throw alreadyReserved(itemId, customerId);
        }
        throw ReservationWriter.refusal(switch ((int) code) {
            case (int) NOT_STARTED -> ErrorCode.SESSION_NOT_STARTED;
            case (int) ENDED -> ErrorCode.SESSION_ENDED;
            case (int) WITHDRAWN -> ErrorCode.ITEM_WITHDRAWN;
            case (int) LIMIT -> ErrorCode.LIMIT_EXCEEDED;
            case (int) SOLD_OUT -> ErrorCode.SOLD_OUT;
            default -> throw new IllegalStateException("Mã trả lạ của script RESERVE: " + code);
        });
    }

    /**
     * Chỉ trả {@code false} khi CHẮC CHẮN lệnh chưa tới Redis: không mở được kết nối, hoặc Lettuce từ chối ngay vì đang mất
     * kết nối ({@code REJECT_COMMANDS}; hai lỗi này Spring dịch thành hai kiểu khác nhau nên phải xét cả thông báo).
     */
    private static boolean mayHaveRun(DataAccessException failure) {
        if (failure instanceof RedisConnectionFailureException) {
            return false;
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains("Commands are rejected")) {
                return false;
            }
        }
        return true;
    }

    /** @throws ApiException {@code 503} khi hoàn tác cũng lỗi: suất có thể bị kẹt, ghi {@code ERROR} để đối soát */
    private void giveBackToRedis(long customerId, PurchaseRequest request, UUID reservationId) {
        try {
            redis.execute(FlashSaleScripts.ROLLBACK,
                    List.of(FlashSaleKeys.stock(request.itemId()), FlashSaleKeys.buyers(request.itemId())),
                    Integer.toString(request.quantity()), Long.toString(customerId));
        } catch (DataAccessException ex) {
            log.error("Hoàn tác Redis lỗi, suất có thể bị kẹt (món {}, khách {}, số lượng {}, mã giữ chỗ {}, {})",
                    request.itemId(), customerId, request.quantity(), reservationId, ex.getClass().getSimpleName());
            throw ReservationWriter.refusal(ErrorCode.RESERVATION_UNAVAILABLE);
        }
    }

    /** {@code 409} "đã mua", kèm lượt giữ của CHÍNH khách nếu tra được (FR-115). */
    private ApiException alreadyReserved(long itemId, long customerId) {
        ApiException plain = ReservationWriter.refusal(ErrorCode.ALREADY_RESERVED);
        Optional<ReservationLookup.Held> held;
        try {
            held = lookup.findHeld(itemId, customerId);
        } catch (DataAccessException ex) {
            log.warn("Khách đã mua nhưng không tra được lượt giữ (món {}, khách {}): {}", itemId, customerId,
                    ex.getClass().getSimpleName());
            return plain;
        }
        if (held.isEmpty()) {
            log.warn("Khách có trong fs:buyers nhưng không có lượt giữ nào (món {}, khách {}): suất có thể bị kẹt",
                    itemId, customerId);
            return plain;
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("reservationId", held.get().reservationId());
        details.put("expiresAt", held.get().expiresAt());
        return new ApiException(plain.status(), plain.code(), plain.getMessage(), List.of(), details);
    }

    /**
     * Script không thấy đủ khóa. Nếu cơ sở dữ liệu nói món {@code APPROVED} và phiên {@code ACTIVE} thì khóa đã mất giữa phiên
     * (sự cố vận hành, FR-106): ghi cảnh báo. Phép đọc lỗi thì bỏ qua, không đổi kết quả của khách.
     */
    private void warnIfKeysLost(long itemId) {
        try {
            List<Long> sessions = jdbc.queryForList("""
                    SELECT i.session_id FROM flash_sale_items i JOIN flash_sale_sessions s ON s.id = i.session_id
                    WHERE i.id = ? AND i.status = 'APPROVED' AND s.status = 'ACTIVE'""", Long.class, itemId);
            sessions.forEach(sessionId -> log.warn(
                    "Thiếu khóa Redis của suất bán đang mở bán (món {}, phiên {}): từ chối mua, không tự tạo lại",
                    itemId, sessionId));
        } catch (DataAccessException ex) {
            log.debug("Không kiểm được khóa mất của món {}: {}", itemId, ex.getClass().getSimpleName());
        }
    }

    /** Cảnh báo đủ để đối soát (FR-117), không dữ liệu cá nhân. */
    private static void warn(String reason, long customerId, PurchaseRequest request, UUID reservationId,
            Throwable cause) {
        log.warn("Chưa giữ được suất: {} (món {}, khách {}, số lượng {}, mã giữ chỗ {}, {})", reason,
                request.itemId(), customerId, request.quantity(), reservationId, cause.getClass().getSimpleName());
    }
}

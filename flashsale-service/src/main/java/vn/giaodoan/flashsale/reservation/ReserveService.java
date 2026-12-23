package vn.giaodoan.flashsale.reservation;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.redis.FlashSaleScripts;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Giữ suất (UC16; tính năng 014; FR-101 đến FR-116): kiểm dữ liệu, rồi script {@code RESERVE} trừ suất nguyên tử ở Redis,
 * rồi giao dịch ghi của {@link ReservationWriter}. Không gọi service nào khác (FR-112).
 *
 * <p>Hoàn tác Redis (Phase P1; research.md D209, D210) CHỈ khi chắc chắn cơ sở dữ liệu chưa ghi gì: bước đầu của giao dịch
 * từ chối, hoặc không mở được giao dịch. Lỗi cơ sở dữ liệu khác: chưa biết đã ghi hay chưa nên giữ nguyên Redis và trả
 * {@code 503} (có thể kẹt một suất, không bao giờ bán vượt).
 *
 * <p>Nhật ký chỉ có mã món, mã khách dạng số, số lượng và tên lớp ngoại lệ: không dữ liệu nhận hàng, không thông báo của
 * ngoại lệ (thông báo của PostgreSQL chứa nội dung dòng; FR-113).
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

    private final PurchaseValidator validator;
    private final StringRedisTemplate redis;
    private final ReservationWriter writer;
    private final ReservationLookup lookup;
    private final JdbcTemplate jdbc;
    private final FlashSaleProperties properties;
    private final Clock clock;

    public ReserveService(PurchaseValidator validator, StringRedisTemplate redis, ReservationWriter writer,
            ReservationLookup lookup, JdbcTemplate jdbc, FlashSaleProperties properties, Clock clock) {
        this.validator = validator;
        this.redis = redis;
        this.writer = writer;
        this.lookup = lookup;
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * @param customerId mã khách do Gateway gắn ({@code X-User-Id})
     * @param body       thân yêu cầu nguyên văn
     * @throws ApiException dữ liệu sai, bị từ chối, hoặc chưa giữ được suất
     */
    public ReservationWriter.Reservation purchase(long customerId, String body) {
        PurchaseRequest request = validator.validate(body);
        // một giờ duy nhất cho cả yêu cầu, chính xác tới mili giây (Lua, created_at, expires_at, sự kiện)
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        takeFromRedis(customerId, request, now);
        try {
            return writer.write(customerId, request, now);
        } catch (ApiException refusal) {
            giveBackToRedis(customerId, request);
            throw refusal;
        } catch (ReservationWriter.NotStartedException ex) {
            giveBackToRedis(customerId, request);
            warnUnavailable("không mở được giao dịch, đã hoàn tác Redis", customerId, request, ex.getCause());
            throw ReservationWriter.refusal(ErrorCode.RESERVATION_UNAVAILABLE);
        } catch (DataAccessException | TransactionException ex) {
            warnUnavailable("lỗi cơ sở dữ liệu khi ghi, không rõ đã ghi hay chưa, giữ nguyên Redis", customerId,
                    request, ex);
            throw ReservationWriter.refusal(ErrorCode.RESERVATION_UNAVAILABLE);
        }
    }

    /** Trừ suất ở Redis; trả về bình thường nghĩa là đã trừ, mọi kết quả khác là ngoại lệ và Redis không đổi. */
    private void takeFromRedis(long customerId, PurchaseRequest request, Instant now) {
        long itemId = request.itemId();
        Long outcome = redis.execute(FlashSaleScripts.RESERVE,
                List.of(FlashSaleKeys.item(itemId), FlashSaleKeys.stock(itemId), FlashSaleKeys.buyers(itemId)),
                Integer.toString(request.quantity()), Long.toString(customerId), Long.toString(now.toEpochMilli()),
                Long.toString(properties.lifecycle().keyTtlAfterEnd().toMillis()));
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

    private void giveBackToRedis(long customerId, PurchaseRequest request) {
        redis.execute(FlashSaleScripts.ROLLBACK,
                List.of(FlashSaleKeys.stock(request.itemId()), FlashSaleKeys.buyers(request.itemId())),
                Integer.toString(request.quantity()), Long.toString(customerId));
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

    private static void warnUnavailable(String reason, long customerId, PurchaseRequest request, Throwable cause) {
        log.warn("Chưa giữ được suất: {} (món {}, khách {}, số lượng {}, {})", reason, request.itemId(), customerId,
                request.quantity(), cause.getClass().getSimpleName());
    }
}

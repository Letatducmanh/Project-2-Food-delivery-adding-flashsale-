package vn.giaodoan.flashsale.session;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.redis.SessionKeyInvalidator;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;
import vn.giaodoan.flashsale.web.PageParams;
import vn.giaodoan.flashsale.web.PageResponse;

/**
 * Quản lý phiên của Admin (UC34; FR-101–FR-106; research.md D190, D197, D201). Mỗi thao tác ghi chạy trong MỘT giao dịch ngắn
 * do {@link TransactionTemplate} điều khiển, để lỗi của ràng buộc (chồng khung giờ {@code 23P01}, khóa lạc quan) bắt được
 * NGOÀI giao dịch và đổi thành lỗi nghiệp vụ {@code 409}, không phải {@code 500}. Sau khi commit mới xóa khóa Redis của phiên
 * (D197), lỗi Redis không làm yêu cầu lỗi.
 */
@Service
public class SessionService {

    /** Mã SQLSTATE của {@code exclusion_violation} ({@code ex_flash_sale_sessions_overlap}). */
    static final String EXCLUSION_VIOLATION = "23P01";

    /** SQLSTATE {@code deadlock_detected}. */
    static final String DEADLOCK_DETECTED = "40P01";

    private static final int MAX_DEADLOCK_ATTEMPTS = 3;

    private static final Pageable ONE = PageRequest.of(0, 1);

    private final FlashSaleSessionRepository sessions;
    private final TransactionTemplate tx;
    private final SessionKeyInvalidator invalidator;
    private final FlashSaleProperties properties;
    private final Clock clock;

    public SessionService(FlashSaleSessionRepository sessions, TransactionTemplate tx, SessionKeyInvalidator invalidator,
            FlashSaleProperties properties, Clock clock) {
        this.sessions = sessions;
        this.tx = tx;
        this.invalidator = invalidator;
        this.properties = properties;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- đọc

    /**
     * Danh sách phiên, lọc theo trạng thái (tùy chọn). Sắp theo giờ bắt đầu: tăng dần cho {@code SCHEDULED}, {@code ACTIVE};
     * giảm dần cho {@code ENDED}, {@code CANCELLED} và khi không lọc.
     */
    public PageResponse<AdminSessionView> list(String status, Integer page, Integer size) {
        SessionStatus filter = parseStatus(status);
        PageParams params = PageParams.of(page, size, properties.paging());
        boolean ascending = filter == SessionStatus.SCHEDULED || filter == SessionStatus.ACTIVE;
        Sort sort = ascending ? Sort.by("startAt", "id") : Sort.by(Sort.Order.desc("startAt"), Sort.Order.desc("id"));
        Pageable pageable = PageRequest.of(params.page(), params.size(), sort);
        Page<FlashSaleSession> result = filter == null ? sessions.findAll(pageable)
                : sessions.findByStatus(filter, pageable);
        return PageResponse.of(result, result.getContent().stream().map(AdminSessionView::of).toList());
    }

    private static SessionStatus parseStatus(String status) {
        if (status == null || status.isEmpty()) {
            return null;
        }
        try {
            return SessionStatus.valueOf(status);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    List.of(new FieldError("status", "Trạng thái phải là SCHEDULED, ACTIVE, ENDED hoặc CANCELLED")));
        }
    }

    // ---------------------------------------------------------------- ghi

    public AdminSessionView create(long adminId, SessionRequest request) {
        Instant now = clock.instant();
        SessionValidator.Parsed parsed = SessionValidator.validate(request.name(), request.startAt(), request.endAt(),
                null, false, now);
        FlashSaleSession saved;
        try {
            saved = executeRetryingDeadlock(() -> tx.execute(status -> {
                failIfOverlapping(parsed, null);
                return sessions.saveAndFlush(new FlashSaleSession(parsed.name(), parsed.startAt(), parsed.endAt(),
                        adminId, now));
            }));
        } catch (RuntimeException ex) {
            throw translate(ex, parsed, null);
        }
        return AdminSessionView.of(saved);
    }

    public AdminSessionView update(long sessionId, UpdateSessionRequest request) {
        Instant now = clock.instant();
        SessionValidator.Parsed parsed = SessionValidator.validate(request.name(), request.startAt(), request.endAt(),
                request.version(), true, now);
        FlashSaleSession saved;
        try {
            saved = executeRetryingDeadlock(() -> tx.execute(status -> {
                FlashSaleSession session = scheduledAtVersion(sessionId, parsed.version());
                failIfOverlapping(parsed, sessionId);
                session.edit(parsed.name(), parsed.startAt(), parsed.endAt(), now);
                return sessions.saveAndFlush(session);
            }));
        } catch (RuntimeException ex) {
            throw translate(ex, parsed, sessionId);
        }
        invalidator.invalidate(sessionId);
        return AdminSessionView.of(saved);
    }

    public AdminSessionView cancel(long sessionId, CancelSessionRequest request) {
        Instant now = clock.instant();
        SessionValidator.validateCancel(request.reason(), request.version());
        String reason = SessionValidator.validateReason(request.reason());
        FlashSaleSession saved;
        try {
            saved = tx.execute(status -> {
                FlashSaleSession session = scheduledAtVersion(sessionId, request.version());
                session.cancel(reason, now);
                return sessions.saveAndFlush(session);
            });
        } catch (RuntimeException ex) {
            throw translate(ex, null, sessionId);
        }
        invalidator.invalidate(sessionId);
        return AdminSessionView.of(saved);
    }

    /**
     * Hai INSERT hoặc UPDATE đồng thời vào ràng buộc EXCLUDE chồng giờ có thể làm PostgreSQL chọn một bên làm nạn nhân của
     * deadlock (SQLSTATE {@code 40P01}) thay vì báo {@code 23P01}. Đó không phải lỗi hệ thống: bên bị chọn thử lại giao dịch
     * (tối đa 3 lần); lần thử lại thấy phiên của bên thắng ở bước kiểm trước hoặc gặp {@code 23P01}, cả hai đều thành
     * {@code 409 SESSION_OVERLAP}.
     */
    private <T> T executeRetryingDeadlock(java.util.function.Supplier<T> action) {
        for (int attempt = 1; ; attempt++) {
            try {
                return action.get();
            } catch (RuntimeException ex) {
                if (attempt >= MAX_DEADLOCK_ATTEMPTS || !isDeadlock(ex)) {
                    throw ex;
                }
            }
        }
    }

    // ---------------------------------------------------------------- kiểm tra trong giao dịch

    /** Đọc phiên rồi kiểm theo thứ tự: tồn tại (404), còn SCHEDULED (409), đúng version (409). */
    private FlashSaleSession scheduledAtVersion(long sessionId, int version) {
        FlashSaleSession session = sessions.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.SESSION_NOT_FOUND,
                        "Không tìm thấy phiên"));
        if (session.getStatus() != SessionStatus.SCHEDULED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.SESSION_NOT_SCHEDULED,
                    "Chỉ sửa hoặc hủy được phiên sắp diễn ra", List.of(), Map.of("currentStatus", session.getStatus()));
        }
        if (session.getVersion() != version) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.VERSION_CONFLICT,
                    "Phiên đã được thay đổi, hãy tải lại rồi thử lại");
        }
        return session;
    }

    /** Kiểm trước để nêu được phiên bị chồng; ràng buộc của database là chốt cuối (xem {@link #translate}). */
    private void failIfOverlapping(SessionValidator.Parsed parsed, Long selfId) {
        List<FlashSaleSession> overlapping = selfId == null
                ? sessions.findOverlapping(parsed.startAt(), parsed.endAt(), ONE)
                : sessions.findOverlappingExcluding(parsed.startAt(), parsed.endAt(), selfId, ONE);
        if (!overlapping.isEmpty()) {
            throw overlap(overlapping.get(0));
        }
    }

    private static ApiException overlap(FlashSaleSession other) {
        Map<String, Object> overlapping = new LinkedHashMap<>();
        overlapping.put("id", other.getId());
        overlapping.put("name", other.getName());
        overlapping.put("startAt", other.getStartAt().toString());
        overlapping.put("endAt", other.getEndAt().toString());
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.SESSION_OVERLAP, "Khung giờ trùng với phiên đã có",
                List.of(), Map.of("overlapping", overlapping));
    }

    // ---------------------------------------------------------------- đổi lỗi ràng buộc thành lỗi nghiệp vụ

    /**
     * Đổi lỗi của ràng buộc thành lỗi nghiệp vụ: vi phạm {@code ex_flash_sale_sessions_overlap} (SQLSTATE {@code 23P01}, hai
     * yêu cầu cùng qua bước kiểm trước) thành {@code 409 SESSION_OVERLAP}; khóa lạc quan thành {@code 409 VERSION_CONFLICT}.
     * Chạy NGOÀI giao dịch đã rollback nên truy vấn lại phiên chồng được; nếu phiên đó vừa biến mất do đua thì trả lỗi
     * không kèm {@code details}.
     */
    private ApiException translate(RuntimeException ex, SessionValidator.Parsed parsed, Long selfId) {
        if (ex instanceof ApiException api) {
            return api;
        }
        if (ex instanceof ObjectOptimisticLockingFailureException) {
            return new ApiException(HttpStatus.CONFLICT, ErrorCode.VERSION_CONFLICT,
                    "Phiên đã được thay đổi, hãy tải lại rồi thử lại");
        }
        if (isExclusionViolation(ex)) {
            if (parsed != null) {
                List<FlashSaleSession> overlapping = selfId == null
                        ? sessions.findOverlapping(parsed.startAt(), parsed.endAt(), ONE)
                        : sessions.findOverlappingExcluding(parsed.startAt(), parsed.endAt(), selfId, ONE);
                if (!overlapping.isEmpty()) {
                    return overlap(overlapping.get(0));
                }
            }
            return new ApiException(HttpStatus.CONFLICT, ErrorCode.SESSION_OVERLAP, "Khung giờ trùng với phiên đã có");
        }
        throw ex;
    }

    private static boolean isDeadlock(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; current != null && depth < 20; depth++) {
            if (current instanceof SQLException sql && DEADLOCK_DETECTED.equals(sql.getSQLState())) {
                return true;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }

    /** Có SQLSTATE 23P01 (exclusion_violation) hoặc tên ràng buộc chồng giờ trong chuỗi nguyên nhân. */
    private static boolean isExclusionViolation(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; current != null && depth < 20; depth++) {
            if (current instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
            String message = current.getMessage();
            if (message != null && message.contains("ex_flash_sale_sessions_overlap")) {
                return true;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }
}

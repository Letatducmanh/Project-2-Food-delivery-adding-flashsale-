package vn.giaodoan.flashsale.item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.session.FlashSaleSession;
import vn.giaodoan.flashsale.session.FlashSaleSessionRepository;
import vn.giaodoan.flashsale.session.MerchantSessionView;
import vn.giaodoan.flashsale.session.SessionStatus;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;
import vn.giaodoan.flashsale.web.PageParams;
import vn.giaodoan.flashsale.web.PageResponse;

/**
 * Các danh sách chỉ đọc của đăng ký món (FR-201, FR-208, FR-209; contracts/merchant-api.md mục 1, 3,
 * contracts/admin-api.md mục 5): phiên mở đăng ký cho Merchant, đăng ký CỦA CHÍNH Merchant, đăng ký của một phiên cho Admin.
 * Mỗi dòng đăng ký kèm trạng thái của phiên.
 */
@Service
public class ItemQueryService {

    private final FlashSaleItemRepository items;
    private final FlashSaleSessionRepository sessions;
    private final FlashSaleProperties properties;

    public ItemQueryService(FlashSaleItemRepository items, FlashSaleSessionRepository sessions,
            FlashSaleProperties properties) {
        this.items = items;
        this.sessions = sessions;
        this.properties = properties;
    }

    /** Phiên đang mở đăng ký: chỉ {@code SCHEDULED}, theo giờ bắt đầu tăng dần. */
    public PageResponse<MerchantSessionView> openSessions(Integer page, Integer size) {
        PageParams params = PageParams.of(page, size, properties.paging());
        Pageable pageable = PageRequest.of(params.page(), params.size(), Sort.by("startAt", "id"));
        Page<FlashSaleSession> result = sessions.findByStatus(SessionStatus.SCHEDULED, pageable);
        return PageResponse.of(result, result.getContent().stream().map(MerchantSessionView::of).toList());
    }

    /** Đăng ký của {@code merchantId} (lọc theo phiên nếu có), mới nhất trước. */
    public PageResponse<MerchantItemView> myItems(long merchantId, Long sessionId, Integer page, Integer size) {
        PageParams params = PageParams.of(page, size, properties.paging());
        Pageable pageable = PageRequest.of(params.page(), params.size(),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<FlashSaleItem> result = sessionId == null ? items.findByMerchantId(merchantId, pageable)
                : items.findByMerchantIdAndSessionId(merchantId, sessionId, pageable);
        Map<Long, SessionStatus> sessionStatuses = sessionStatuses(result.getContent());
        return PageResponse.of(result, result.getContent().stream()
                .map(item -> MerchantItemView.of(item, sessionStatuses.get(item.getSessionId()))).toList());
    }

    /** Đăng ký của một phiên ở mọi trạng thái của phiên, theo mã tăng dần; lọc theo trạng thái đăng ký nếu có. */
    public PageResponse<AdminItemView> sessionItems(long sessionId, String status, Integer page, Integer size) {
        PageParams params = PageParams.of(page, size, properties.paging());
        ItemStatus filter = parseStatus(status);
        SessionStatus sessionStatus = sessions.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.SESSION_NOT_FOUND,
                        "Không tìm thấy phiên"))
                .getStatus();
        Pageable pageable = PageRequest.of(params.page(), params.size(), Sort.by("id"));
        Page<FlashSaleItem> result = filter == null ? items.findBySessionId(sessionId, pageable)
                : items.findBySessionIdAndStatus(sessionId, filter, pageable);
        return PageResponse.of(result,
                result.getContent().stream().map(item -> AdminItemView.of(item, sessionStatus)).toList());
    }

    private Map<Long, SessionStatus> sessionStatuses(List<FlashSaleItem> content) {
        Set<Long> ids = content.stream().map(FlashSaleItem::getSessionId).collect(Collectors.toSet());
        Map<Long, SessionStatus> statuses = new HashMap<>();
        sessions.findAllById(ids).forEach(session -> statuses.put(session.getId(), session.getStatus()));
        return statuses;
    }

    private static ItemStatus parseStatus(String status) {
        if (status == null || status.isEmpty()) {
            return null;
        }
        try {
            return ItemStatus.valueOf(status);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    List.of(new FieldError("status", "Trạng thái phải là PENDING, APPROVED, REJECTED hoặc REMOVED")));
        }
    }
}

package vn.giaodoan.order.order;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;
import vn.giaodoan.order.web.FieldError;
import vn.giaodoan.order.web.PageResponse;

/**
 * Xem đơn. Khách (UC19, contracts/order-api.md mục 2–3): mọi truy vấn có điều kiện {@code customer_id = X-User-Id};
 * đơn của khách khác trả đúng như đơn không tồn tại ({@code 404 ORDER_NOT_FOUND}). Quán (UC25,
 * contracts/merchant-order-api.md mục 1–3): danh sách lọc {@code merchant_id = X-User-Id}; chi tiết đơn của quán khác
 * trả {@code 403 FORBIDDEN}.
 */
@Service
@Transactional(readOnly = true)
public class OrderQueryService {

    public static final String NOT_FOUND_MESSAGE = "Không tìm thấy đơn hàng";

    /** {@code created_at} giảm dần rồi {@code id} giảm dần. */
    static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    /** {@code confirm_deadline} tăng dần rồi {@code id} tăng dần. */
    static final Sort SOONEST_DEADLINE_FIRST = Sort.by(Sort.Order.asc("confirmDeadline"), Sort.Order.asc("id"));

    /** {@code created_at} tăng dần rồi {@code id} tăng dần. */
    static final Sort OLDEST_FIRST = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));

    static final List<OrderStatus> IN_PROGRESS = List.of(OrderStatus.CONFIRMED, OrderStatus.PREPARING,
            OrderStatus.DELIVERING);

    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OrderDetailMapper mapper;

    OrderQueryService(OrderRepository orders, OrderItemRepository items, OrderDetailMapper mapper) {
        this.orders = orders;
        this.items = items;
        this.mapper = mapper;
    }

    /** "Đơn của tôi". {@code status}, {@code page}, {@code size} sai thì gom vào một {@code 400}. */
    public PageResponse<OrderSummary> list(long customerId, String status, int page, int size) {
        OrderStatus filter = parseStatusAndPage(status, page, size);
        Pageable pageable = PageRequest.of(page, size, NEWEST_FIRST);
        Page<Order> result = filter == null ? orders.findByCustomerId(customerId, pageable)
                : orders.findByCustomerIdAndStatus(customerId, filter, pageable);
        return PageResponse.of(result, summaries(result.getContent()));
    }

    public OrderDetail detail(long customerId, long orderId) {
        return mapper.toDetail(orders.findByIdAndCustomerId(orderId, customerId).orElseThrow(OrderQueryService::notFound));
    }

    /** Đơn chờ xác nhận của quán, sắp hết hạn trước ({@code confirm_deadline} rồi {@code id} tăng dần). */
    public PageResponse<MerchantOrderSummary> merchantPending(long merchantId, int page, int size) {
        PageResponse.validate(page, size);
        Page<Order> result = orders.findByMerchantIdAndStatus(merchantId, OrderStatus.PENDING_CONFIRMATION,
                PageRequest.of(page, size, SOONEST_DEADLINE_FIRST));
        return PageResponse.of(result, merchantSummaries(result.getContent()));
    }

    /** Đơn đang xử lý của quán ({@code CONFIRMED}, {@code PREPARING}, {@code DELIVERING}), cũ trước. */
    public PageResponse<MerchantOrderSummary> merchantInProgress(long merchantId, int page, int size) {
        PageResponse.validate(page, size);
        Page<Order> result = orders.findByMerchantIdAndStatusIn(merchantId, IN_PROGRESS,
                PageRequest.of(page, size, OLDEST_FIRST));
        return PageResponse.of(result, merchantSummaries(result.getContent()));
    }

    /** Chi tiết đơn ở mọi trạng thái; không có → {@code 404}, có nhưng của quán khác → {@code 403}. */
    public OrderDetail merchantDetail(long merchantId, long orderId) {
        Order order = orders.findById(orderId).orElseThrow(OrderQueryService::notFound);
        if (order.getMerchantId() != merchantId) {
            throw OrderTransitionService.forbidden();
        }
        return mapper.toDetail(order);
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.ORDER_NOT_FOUND, NOT_FOUND_MESSAGE);
    }

    /**
     * Kiểm {@code status} (một giá trị của {@link OrderStatus}, đúng chữ hoa) cùng {@code page}, {@code size}; trả trạng
     * thái lọc hoặc {@code null} khi không lọc.
     */
    static OrderStatus parseStatusAndPage(String status, int page, int size) {
        List<FieldError> errors = new ArrayList<>();
        OrderStatus filter = null;
        if (status != null) {
            for (OrderStatus candidate : OrderStatus.values()) {
                if (candidate.name().equals(status)) {
                    filter = candidate;
                }
            }
            if (filter == null) {
                errors.add(new FieldError("status", "Trạng thái đơn không hợp lệ"));
            }
        }
        try {
            PageResponse.validate(page, size);
        } catch (ApiException ex) {
            errors.addAll(ex.errors());
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
        return filter;
    }

    /** Dòng tóm tắt cho các đơn của một trang; {@code itemCount} lấy bằng một truy vấn gộp. */
    List<OrderSummary> summaries(List<Order> page) {
        if (page.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> counts = itemCounts(page);
        return page.stream()
                .map(order -> new OrderSummary(order.getId(), order.getOrderCode(), order.getRestaurantName(),
                        order.getStatus(), order.getPaymentMethod(), order.getTotalAmount(),
                        counts.getOrDefault(order.getId(), 0L), order.getCreatedAt()))
                .toList();
    }

    private Map<Long, Long> itemCounts(List<Order> page) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : items.sumQuantities(page.stream().map(Order::getId).toList())) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }

    List<MerchantOrderSummary> merchantSummaries(List<Order> page) {
        if (page.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> counts = itemCounts(page);
        return page.stream()
                .map(order -> new MerchantOrderSummary(order.getId(), order.getOrderCode(), order.getStatus(),
                        order.getTotalAmount(), order.getPaymentMethod(), counts.getOrDefault(order.getId(), 0L),
                        order.getRecipientName(), order.getCreatedAt(),
                        order.getStatus() == OrderStatus.PENDING_CONFIRMATION ? order.getConfirmDeadline() : null,
                        mapper.remainingSeconds(order)))
                .toList();
    }
}

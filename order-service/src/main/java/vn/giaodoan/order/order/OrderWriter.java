package vn.giaodoan.order.order;

import java.sql.SQLException;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.order.outbox.OrderEventWriter;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Ghi đơn mới trong MỘT giao dịch (research.md D87, D88 bước 9): {@code orders} (gồm {@code idempotency_key}),
 * {@code order_items}, mốc đầu của {@code order_status_history}, sự kiện {@code OrderCreated}. Giao dịch đặt
 * {@code SET LOCAL lock_timeout = '3s'}: lệnh chèn chờ trên chỉ mục duy nhất của một yêu cầu cùng khóa chưa xác nhận quá
 * 3 giây thì {@code 409 ORDER_REQUEST_IN_PROGRESS}.
 */
@Component
public class OrderWriter {

    static final String IDEMPOTENCY_CONSTRAINT = "uq_orders_customer_idempotency";
    static final String ORDER_CODE_CONSTRAINT = "uq_orders_code";
    static final String LOCK_NOT_AVAILABLE = "55P03";
    static final String IN_PROGRESS_MESSAGE = "Đơn hàng đang được xử lý, vui lòng thử lại sau giây lát";

    /** Một dòng món sẽ chèn: bản chụp tên, ảnh, đơn giá lúc đặt. */
    public record ItemDraft(long dishId, String dishName, String dishImageUrl, long unitPrice, int quantity,
            String note, long lineTotal) {
    }

    /** Đã có đơn khác của cùng khách với cùng khóa ({@code uq_orders_customer_idempotency}). */
    public static class DuplicateIdempotencyKeyException extends RuntimeException {
        DuplicateIdempotencyKeyException(Throwable cause) {
            super("Trùng Idempotency-Key", cause);
        }
    }

    /** Mã đơn đã có ({@code uq_orders_code}): lớp gọi lấy mã mới rồi thử lại. */
    public static class DuplicateOrderCodeException extends RuntimeException {
        DuplicateOrderCodeException(Throwable cause) {
            super("Trùng mã đơn", cause);
        }
    }

    @PersistenceContext
    private EntityManager entityManager;

    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OrderStatusHistoryRepository history;
    private final OrderEventWriter events;

    OrderWriter(OrderRepository orders, OrderItemRepository items, OrderStatusHistoryRepository history,
            OrderEventWriter events) {
        this.orders = orders;
        this.items = items;
        this.history = history;
        this.events = events;
    }

    /**
     * Chèn đơn và mọi thứ đi kèm; lỗi ở bất kỳ bước nào thì rollback cả giao dịch.
     *
     * @throws DuplicateIdempotencyKeyException trùng khóa của khách (yêu cầu cùng khóa đã xác nhận trước)
     * @throws DuplicateOrderCodeException      trùng mã đơn
     * @throws ApiException                     {@code 409 ORDER_REQUEST_IN_PROGRESS} khi chờ khóa quá 3 giây
     */
    @Transactional
    public Order insert(Order order, List<ItemDraft> drafts) {
        try {
            entityManager.createNativeQuery("SET LOCAL lock_timeout = '3s'").executeUpdate();
            Order saved = orders.saveAndFlush(order);
            items.saveAll(drafts.stream()
                    .map(d -> OrderItem.of(saved.getId(), d.dishId(), d.dishName(), d.dishImageUrl(), d.unitPrice(),
                            d.quantity(), d.note(), d.lineTotal()))
                    .toList());
            history.save(OrderStatusHistory.of(saved.getId(), null, OrderStatus.PENDING_CONFIRMATION,
                    ActorType.CUSTOMER, saved.getCustomerId(), null, saved.getCreatedAt()));
            events.writeCreated(saved);
            entityManager.flush();
            return saved;
        } catch (DataAccessException | PersistenceException ex) {
            throw classify(ex);
        }
    }

    private static RuntimeException classify(RuntimeException ex) {
        if (LOCK_NOT_AVAILABLE.equals(sqlState(ex))) {
            return new ApiException(HttpStatus.CONFLICT, ErrorCode.ORDER_REQUEST_IN_PROGRESS, IN_PROGRESS_MESSAGE);
        }
        String constraint = constraintName(ex);
        if (IDEMPOTENCY_CONSTRAINT.equals(constraint)) {
            return new DuplicateIdempotencyKeyException(ex);
        }
        if (ORDER_CODE_CONSTRAINT.equals(constraint)) {
            return new DuplicateOrderCodeException(ex);
        }
        return ex;
    }

    /** SQLState của lỗi JDBC gốc trong chuỗi nguyên nhân, hoặc {@code null}. */
    static String sqlState(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }

    /** Tên ràng buộc bị vi phạm trong chuỗi nguyên nhân, hoặc {@code null}. */
    static String constraintName(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && violation.getConstraintName() != null) {
                return violation.getConstraintName();
            }
            if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState()) && sql.getMessage() != null) {
                if (sql.getMessage().contains(IDEMPOTENCY_CONSTRAINT)) {
                    return IDEMPOTENCY_CONSTRAINT;
                }
                if (sql.getMessage().contains(ORDER_CODE_CONSTRAINT)) {
                    return ORDER_CODE_CONSTRAINT;
                }
            }
        }
        return null;
    }
}

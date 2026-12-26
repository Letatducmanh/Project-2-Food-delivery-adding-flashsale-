package vn.giaodoan.order.flashsale;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import vn.giaodoan.order.config.FlashSaleOrderProperties;
import vn.giaodoan.order.order.ActorType;
import vn.giaodoan.order.order.Order;
import vn.giaodoan.order.order.OrderItem;
import vn.giaodoan.order.order.OrderItemRepository;
import vn.giaodoan.order.order.OrderPricing;
import vn.giaodoan.order.order.OrderRepository;
import vn.giaodoan.order.order.OrderStatusHistory;
import vn.giaodoan.order.order.OrderStatusHistoryRepository;
import vn.giaodoan.order.outbox.OrderEventWriter;

/**
 * Phần TRONG giao dịch của việc tạo đơn Flash Sale (tính năng 015; research.md D225 bước 8–12, D226–D228). Chạy trong
 * giao dịch của {@code IdempotentEventProcessor} nên đơn, dòng món, mốc lịch sử, {@code OrderCreated} và dấu đã xử lý
 * cùng commit hoặc cùng rollback. Không có lời gọi mạng ở đây.
 */
@Component
public class FlashSaleOrderWriter {

    private static final String RESERVATION_CONSTRAINT = "uq_orders_reservation";
    private static final String ORDER_CODE_CONSTRAINT = "uq_orders_code";

    /** Lượt giữ này vừa được một giao dịch khác tạo đơn: lớp gọi chạy lại để thấy đơn và bỏ qua. */
    public static class DuplicateReservationException extends RuntimeException {
        DuplicateReservationException() {
            super("Lượt giữ đã có đơn");
        }
    }

    /** Mã đơn đã có: lớp gọi lấy mã mới rồi thử lại. */
    public static class DuplicateOrderCodeException extends RuntimeException {
        DuplicateOrderCodeException() {
            super("Trùng mã đơn");
        }
    }

    /** Giao dịch ghi lâu quá ngân sách W (D226): hoàn tác toàn bộ. */
    public static class WriteBudgetExceededException extends RuntimeException {
        WriteBudgetExceededException() {
            super("Ghi đơn quá ngân sách thời gian");
        }
    }

    private final EntityManager entityManager;
    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OrderStatusHistoryRepository history;
    private final OrderEventWriter events;
    private final FlashSaleOrderProperties properties;
    private final Clock clock;

    FlashSaleOrderWriter(EntityManager entityManager, OrderRepository orders, OrderItemRepository items,
            OrderStatusHistoryRepository history, OrderEventWriter events, FlashSaleOrderProperties properties,
            Clock clock) {
        this.entityManager = entityManager;
        this.orders = orders;
        this.items = items;
        this.history = history;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Tạo đơn của lượt giữ, hoặc không làm gì khi lượt giữ đã có đơn hay đã quá hạn.
     *
     * @throws DuplicateReservationException trùng {@code uq_orders_reservation}
     * @throws DuplicateOrderCodeException   trùng {@code uq_orders_code}
     * @throws WriteBudgetExceededException  ghi lâu quá ngân sách
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void write(FlashSaleReservedEvent event, String orderCode, long shippingFee) {
        limitTransaction();
        if (orders.existsByFlashSaleReservationId(event.reservationId())) {
            return;
        }
        Instant now = clock.instant();
        if (event.expiredAt(now)) {
            return;
        }
        try {
            insert(event, orderCode, shippingFee, now);
        } catch (DataAccessException | PersistenceException ex) {
            throw classify(ex);
        }
        // Mọi câu ghi đã xuống PostgreSQL (flush); sau đây chỉ còn COMMIT
        if (Duration.between(now, clock.instant()).compareTo(properties.write().maxDuration()) > 0) {
            throw new WriteBudgetExceededException();
        }
    }

    /** {@code SET LOCAL} ba giới hạn: chỉ có hiệu lực trong giao dịch này (D226). */
    private void limitTransaction() {
        FlashSaleOrderProperties.Write write = properties.write();
        entityManager.createNativeQuery("SELECT set_config('lock_timeout', :lock, true),"
                + " set_config('statement_timeout', :statement, true),"
                + " set_config('idle_in_transaction_session_timeout', :idle, true)")
                .setParameter("lock", millis(write.lockTimeout()))
                .setParameter("statement", millis(write.statementTimeout()))
                .setParameter("idle", millis(write.idleTimeout()))
                .getSingleResult();
    }

    private static String millis(Duration duration) {
        return duration.toMillis() + "ms";
    }

    private void insert(FlashSaleReservedEvent event, String orderCode, long shippingFee, Instant now) {
        OrderPricing pricing = OrderPricing.of(
                List.of(new OrderPricing.Line(event.salePrice(), event.quantity())), shippingFee);
        UUID reservationId = event.reservationId();
        Order order = orders.saveAndFlush(Order.newFlashSale(orderCode, event.customerId(), event.restaurantId(),
                event.restaurantName(), event.merchantId(),
                new Order.Delivery(event.recipientName(), event.recipientPhone(), event.deliveryStreet(),
                        event.deliveryWard(), event.deliveryProvince(), event.deliveryNote()),
                pricing, now, event.expiresAt(), reservationId));
        items.save(OrderItem.flashSale(order.getId(), event.dishId(), event.dishName(), event.dishImageUrl(),
                event.salePrice(), event.originalPrice(), event.quantity(), pricing.lineTotals().get(0)));
        history.save(OrderStatusHistory.of(order.getId(), null, order.getStatus(), ActorType.SYSTEM, null, null, now));
        events.writeCreated(order);
        entityManager.flush();
    }

    private static RuntimeException classify(RuntimeException ex) {
        String constraint = violatedConstraint(ex);
        if (RESERVATION_CONSTRAINT.equals(constraint)) {
            return new DuplicateReservationException();
        }
        if (ORDER_CODE_CONSTRAINT.equals(constraint)) {
            return new DuplicateOrderCodeException();
        }
        return ex;
    }

    /**
     * Chỉ so TÊN ràng buộc: thông báo lỗi gốc của PostgreSQL chứa nội dung dòng bị từ chối nên không được đưa vào nhật ký
     * hay ngoại lệ (research.md D227).
     */
    private static String violatedConstraint(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                return violation.getConstraintName();
            }
        }
        return null;
    }
}

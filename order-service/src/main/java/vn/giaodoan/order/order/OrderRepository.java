package vn.giaodoan.order.order;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Kho đơn. Đổi trạng thái KHÔNG qua {@code save}: dùng câu cập nhật có điều kiện (research.md D93). */
public interface OrderRepository extends JpaRepository<Order, Long> {

    /** Đơn đã tạo bằng khóa {@code Idempotency-Key} này của khách (chỉ mục {@code uq_orders_customer_idempotency}). */
    Optional<Order> findByCustomerIdAndIdempotencyKey(long customerId, String idempotencyKey);

    /** Đơn {@code id} nếu thuộc khách {@code customerId}; đơn của khách khác coi như không có. */
    Optional<Order> findByIdAndCustomerId(long id, long customerId);

    /** "Đơn của tôi" (chỉ mục {@code idx_orders_customer_created}); thứ tự do {@code Pageable} truyền vào. */
    Page<Order> findByCustomerId(long customerId, Pageable pageable);

    Page<Order> findByCustomerIdAndStatus(long customerId, OrderStatus status, Pageable pageable);

    /** Đơn của chủ quán ở một trạng thái (chỉ mục {@code idx_orders_merchant_status}). */
    Page<Order> findByMerchantIdAndStatus(long merchantId, OrderStatus status, Pageable pageable);

    /** Đơn của chủ quán ở một trong các trạng thái (chỉ mục {@code idx_orders_merchant_status}). */
    Page<Order> findByMerchantIdAndStatusIn(long merchantId, Collection<OrderStatus> statuses, Pageable pageable);

    /**
     * Đổi trạng thái CÓ ĐIỀU KIỆN (research.md D93): chỉ cập nhật khi đơn vẫn ở {@code from} với đúng {@code version}
     * vừa đọc; tăng {@code version}, ghi {@code updated_at} và cột thời điểm của bước (tham số khác {@code null} mới ghi
     * đè). Hai thao tác cùng lúc: PostgreSQL bắt câu thứ hai chờ khóa dòng rồi kiểm lại điều kiện trên bản mới, nên đúng
     * một câu đổi được dòng.
     *
     * @return số dòng đã đổi: 1 thành công, 0 khi trạng thái hoặc {@code version} đã khác
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Order o SET o.status = :to, o.updatedAt = :now, o.version = o.version + 1,"
            + " o.confirmedAt = COALESCE(:confirmedAt, o.confirmedAt),"
            + " o.preparingAt = COALESCE(:preparingAt, o.preparingAt),"
            + " o.deliveringAt = COALESCE(:deliveringAt, o.deliveringAt),"
            + " o.completedAt = COALESCE(:completedAt, o.completedAt),"
            + " o.cancelledAt = COALESCE(:cancelledAt, o.cancelledAt),"
            + " o.cancelReason = COALESCE(:cancelReason, o.cancelReason),"
            + " o.cancelNote = COALESCE(:cancelNote, o.cancelNote)"
            + " WHERE o.id = :id AND o.status = :from AND o.version = :version")
    int transition(@Param("id") long id, @Param("from") OrderStatus from, @Param("version") int version,
            @Param("to") OrderStatus to, @Param("now") Instant now, @Param("confirmedAt") Instant confirmedAt,
            @Param("preparingAt") Instant preparingAt, @Param("deliveringAt") Instant deliveringAt,
            @Param("completedAt") Instant completedAt, @Param("cancelledAt") Instant cancelledAt,
            @Param("cancelReason") CancelReason cancelReason, @Param("cancelNote") String cancelNote);
}

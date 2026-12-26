package vn.giaodoan.order.order;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Kho đơn. Đổi trạng thái KHÔNG qua {@code save}: dùng câu cập nhật có điều kiện (research.md D93). */
public interface OrderRepository extends JpaRepository<Order, Long> {

    /** Lượt giữ này đã có đơn chưa (tính năng 015, research.md D225 bước 4 và 9; {@code uq_orders_reservation}). */
    boolean existsByFlashSaleReservationId(UUID flashSaleReservationId);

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
     * đè; từ 011 gồm cả {@code payment_status}, {@code paid_at} và {@code confirm_deadline}, để {@code complete} đơn COD
     * đặt "đã trả" trong cùng câu, FR-102). Hai thao tác cùng lúc: PostgreSQL bắt câu thứ hai chờ khóa dòng rồi kiểm lại
     * điều kiện trên bản mới, nên đúng một câu đổi được dòng.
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
            + " o.cancelNote = COALESCE(:cancelNote, o.cancelNote),"
            + " o.paymentStatus = COALESCE(:paymentStatus, o.paymentStatus),"
            + " o.paidAt = COALESCE(:paidAt, o.paidAt),"
            + " o.confirmDeadline = COALESCE(:confirmDeadline, o.confirmDeadline)"
            + " WHERE o.id = :id AND o.status = :from AND o.version = :version")
    int transition(@Param("id") long id, @Param("from") OrderStatus from, @Param("version") int version,
            @Param("to") OrderStatus to, @Param("now") Instant now, @Param("confirmedAt") Instant confirmedAt,
            @Param("preparingAt") Instant preparingAt, @Param("deliveringAt") Instant deliveringAt,
            @Param("completedAt") Instant completedAt, @Param("cancelledAt") Instant cancelledAt,
            @Param("cancelReason") CancelReason cancelReason, @Param("cancelNote") String cancelNote,
            @Param("paymentStatus") PaymentStatus paymentStatus, @Param("paidAt") Instant paidAt,
            @Param("confirmDeadline") Instant confirmDeadline);

    /**
     * Bước {@code PAYMENT_COMPLETED} (research.md D155, D156): một câu đổi cả bốn cột của đơn đã trả,
     * {@code PENDING_PAYMENT} sang {@code PENDING_CONFIRMATION}, {@code payment_status = PAID}, {@code paid_at},
     * {@code confirm_deadline}. Có điều kiện theo cả {@code status} lẫn {@code version} (FR-161, FR-302): đơn đã sang
     * trạng thái khác, hoặc {@code version} đã bị bên khác đổi, thì không đổi dòng nào.
     *
     * @return số dòng đã đổi: 1 thành công, 0 khi trạng thái hoặc {@code version} đã khác
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Order o SET o.status = vn.giaodoan.order.order.OrderStatus.PENDING_CONFIRMATION,"
            + " o.paymentStatus = vn.giaodoan.order.order.PaymentStatus.PAID, o.paidAt = :paidAt,"
            + " o.confirmDeadline = :confirmDeadline, o.updatedAt = :now, o.version = o.version + 1"
            + " WHERE o.id = :id AND o.status = vn.giaodoan.order.order.OrderStatus.PENDING_PAYMENT"
            + " AND o.version = :version")
    int paymentCompleted(@Param("id") long id, @Param("version") int version, @Param("paidAt") Instant paidAt,
            @Param("confirmDeadline") Instant confirmDeadline, @Param("now") Instant now);

    /**
     * Bản sao trạng thái tiền khi payment-service báo đã hoàn (FR-166): chỉ đổi {@code payment_status}, không đổi
     * {@code status}. Có điều kiện để sự kiện nhận lại không tăng {@code version} lần nữa.
     *
     * @return số dòng đã đổi: 1 thành công, 0 khi không có đơn hoặc đơn đã {@code REFUNDED}
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Order o SET o.paymentStatus = vn.giaodoan.order.order.PaymentStatus.REFUNDED,"
            + " o.updatedAt = :now, o.version = o.version + 1"
            + " WHERE o.id = :id AND o.paymentStatus <> vn.giaodoan.order.order.PaymentStatus.REFUNDED")
    int markRefunded(@Param("id") long id, @Param("now") Instant now);
}

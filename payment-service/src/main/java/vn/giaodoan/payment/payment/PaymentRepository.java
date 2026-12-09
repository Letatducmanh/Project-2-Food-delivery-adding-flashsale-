package vn.giaodoan.payment.payment;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Đọc và ghi {@code payments} (research.md D139). Hai câu ghi là SQL thuần:
 *
 * <ul>
 *   <li>{@link #insertIfAbsent}: {@code ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING}; 0 dòng nghĩa là bản ghi
 *       đã có (kể cả do một giao dịch đồng thời vừa commit), và không làm hỏng giao dịch như lỗi trùng khóa;</li>
 *   <li>{@link #changeStatus}: chỉ đổi khi {@code status} và {@code version} còn như đã đọc; 0 dòng nghĩa là bản ghi vừa
 *       bị đổi, phải đọc lại.</li>
 * </ul>
 *
 * Trạng thái truyền dạng chuỗi (tên enum); {@code paid_at} ép kiểu {@code timestamptz} để giá trị {@code null} có kiểu.
 * {@code clearAutomatically}: sau mỗi câu ghi, bản đọc lại không lấy entity cũ trong bộ nhớ đệm của JPA.
 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderId(Long orderId);

    /**
     * Khóa dòng {@code payments} ({@code SELECT ... FOR UPDATE}) cho tới hết giao dịch hiện tại: mọi kết quả thanh toán của
     * cùng một thanh toán xếp hàng ở đây (research.md D151). Phải gọi trong giao dịch.
     */
    @Query(nativeQuery = true, value = "SELECT * FROM payments WHERE id = :id FOR UPDATE")
    Optional<Payment> lockById(@Param("id") long id);

    /** Chữ ký của tính năng 010 (COD): không hạn thanh toán. */
    default int insertIfAbsent(long orderId, String orderCode, long customerId, String method, long amount,
            String status, Instant paidAt) {
        return insertIfAbsent(orderId, orderCode, customerId, method, amount, status, paidAt, null);
    }

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO payments (order_id, order_code, customer_id, method, amount, status, paid_at, payment_deadline)
            VALUES (:orderId, :orderCode, :customerId, :method, :amount, :status, CAST(:paidAt AS timestamptz),
                CAST(:paymentDeadline AS timestamptz))
            ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING""")
    int insertIfAbsent(@Param("orderId") long orderId, @Param("orderCode") String orderCode,
            @Param("customerId") long customerId, @Param("method") String method, @Param("amount") long amount,
            @Param("status") String status, @Param("paidAt") Instant paidAt,
            @Param("paymentDeadline") Instant paymentDeadline);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE payments
            SET status = :newStatus, paid_at = CAST(:paidAt AS timestamptz), version = version + 1, updated_at = now()
            WHERE id = :id AND status = :expectedStatus AND version = :expectedVersion""")
    int changeStatus(@Param("id") long id, @Param("expectedStatus") String expectedStatus,
            @Param("expectedVersion") int expectedVersion, @Param("newStatus") String newStatus,
            @Param("paidAt") Instant paidAt);

    /**
     * Như {@link #changeStatus} nhưng chỉ đặt {@code paid_at} và {@code refunded_at} khi giá trị truyền vào không rỗng (giữ
     * giá trị cũ khi {@code null}), cho các bước của VNPay: {@code PENDING → PAID} đặt {@code paid_at}, {@code PAID →
     * REFUNDED} đặt {@code refunded_at}.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE payments
            SET status = :newStatus, paid_at = COALESCE(CAST(:paidAt AS timestamptz), paid_at),
                refunded_at = COALESCE(CAST(:refundedAt AS timestamptz), refunded_at),
                version = version + 1, updated_at = now()
            WHERE id = :id AND status = :expectedStatus AND version = :expectedVersion""")
    int changeStatusAt(@Param("id") long id, @Param("expectedStatus") String expectedStatus,
            @Param("expectedVersion") int expectedVersion, @Param("newStatus") String newStatus,
            @Param("paidAt") Instant paidAt, @Param("refundedAt") Instant refundedAt);
}

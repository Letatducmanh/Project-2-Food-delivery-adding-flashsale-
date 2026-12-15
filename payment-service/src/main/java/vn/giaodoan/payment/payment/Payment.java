package vn.giaodoan.payment.payment;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Thanh toán của một đơn, ánh xạ ĐỦ cột của {@code payments} ({@code database/payment-service/V1__init_schema.sql}) để
 * {@code ddl-auto=validate} kiểm entity khớp bảng (data-model.md mục 2).
 *
 * <p>Chỉ dùng để ĐỌC. Mọi ghi đi qua hai câu SQL của {@link PaymentRepository} (chèn có xử lý xung đột, cập nhật có điều
 * kiện theo {@code status} và {@code version}), không qua {@code save()}, để không lẫn hai cơ chế khóa lạc quan
 * (research.md D139). {@code @Version} khai báo cột khóa lạc quan cho đúng ý nghĩa của bảng.
 */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private Long id;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(name = "order_code", nullable = false, length = 20)
    private String orderCode;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false, length = 10)
    private PaymentMethod method;

    @Column(name = "amount", nullable = false)
    private Long amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private PaymentStatus status;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "refunded_at")
    private Instant refundedAt;

    /** Hạn thanh toán VNPay (bản sao {@code orders.payment_deadline} từ {@code OrderCreated}); {@code null} với COD. */
    @Column(name = "payment_deadline")
    private Instant paymentDeadline;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    protected Payment() {
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public PaymentMethod getMethod() {
        return method;
    }

    public Long getAmount() {
        return amount;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public Instant getRefundedAt() {
        return refundedAt;
    }

    public Instant getPaymentDeadline() {
        return paymentDeadline;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Integer getVersion() {
        return version;
    }
}

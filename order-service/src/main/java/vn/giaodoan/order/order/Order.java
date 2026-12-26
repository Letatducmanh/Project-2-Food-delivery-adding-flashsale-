package vn.giaodoan.order.order;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Đơn hàng, bảng {@code orders} (V1 + cột {@code idempotency_key} của V2; data-model.md mục 1.1). Tên quán, người nhận,
 * địa chỉ là bản chụp lúc đặt.
 *
 * <p>Thực thể chỉ được CHÈN qua JPA. Mọi lần đổi trạng thái là một câu {@code UPDATE} có điều kiện
 * {@code status = :from AND version = :version} ({@link OrderRepository#transition}, research.md D93); vì vậy
 * {@code version} là cột thường, KHÔNG dùng {@code @Version} (tránh hai cơ chế khóa lạc quan cùng lúc). Không sửa thuộc
 * tính của thực thể đang được quản lý. Các cột V1 chưa dùng ({@code address_id}, {@code voucher_*}) không ánh xạ: luôn
 * {@code NULL}. {@code paid_at} được ánh xạ từ 011 (đơn VNPAY đã trả, đơn COD đã hoàn tất).
 * {@code flash_sale_reservation_id} được ánh xạ từ 015: chỉ đơn {@code FLASH_SALE} có giá trị.
 */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_code", nullable = false, length = 20)
    private String orderCode;

    @Column(name = "customer_id", nullable = false)
    private long customerId;

    @Column(name = "restaurant_id", nullable = false)
    private long restaurantId;

    @Column(name = "restaurant_name", nullable = false, length = 150)
    private String restaurantName;

    @Column(name = "merchant_id", nullable = false)
    private long merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, length = 12)
    private OrderType orderType;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 10)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 25)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 10)
    private PaymentStatus paymentStatus;

    @Column(name = "flash_sale_reservation_id")
    private UUID flashSaleReservationId;

    @Column(name = "recipient_name", nullable = false, length = 100)
    private String recipientName;

    @Column(name = "recipient_phone", nullable = false, length = 15)
    private String recipientPhone;

    @Column(name = "delivery_street", nullable = false, length = 255)
    private String deliveryStreet;

    @Column(name = "delivery_ward", nullable = false, length = 100)
    private String deliveryWard;

    @Column(name = "delivery_province", nullable = false, length = 100)
    private String deliveryProvince;

    @Column(name = "delivery_note", length = 255)
    private String deliveryNote;

    @Column(name = "subtotal", nullable = false)
    private long subtotal;

    @Column(name = "shipping_fee", nullable = false)
    private long shippingFee;

    @Column(name = "discount_amount", nullable = false)
    private long discountAmount;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "payment_deadline")
    private Instant paymentDeadline;

    @Column(name = "confirm_deadline")
    private Instant confirmDeadline;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "preparing_at")
    private Instant preparingAt;

    @Column(name = "delivering_at")
    private Instant deliveringAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancel_reason", length = 25)
    private CancelReason cancelReason;

    @Column(name = "cancel_note", length = 255)
    private String cancelNote;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", length = 64)
    private String requestFingerprint;

    protected Order() {
    }

    /** Thông tin người nhận và địa chỉ giao đã chuẩn hóa (bản chụp lúc đặt). */
    public record Delivery(String recipientName, String recipientPhone, String street, String ward, String province,
            String note) {
    }

    /**
     * Đơn COD mới ở {@code PENDING_CONFIRMATION}, {@code UNPAID}, {@code NORMAL}; {@code payment_deadline = NULL}
     * ({@code ck_orders_cod_no_prepay}), giảm giá 0, {@code version = 0}.
     */
    public static Order newCod(String orderCode, long customerId, long restaurantId, String restaurantName,
            long merchantId, Delivery delivery, OrderPricing pricing, Instant now, Instant confirmDeadline,
            String idempotencyKey, String requestFingerprint) {
        return create(PaymentMethod.COD, OrderStatus.PENDING_CONFIRMATION, null, confirmDeadline, orderCode,
                customerId, restaurantId, restaurantName, merchantId, delivery, pricing, now, idempotencyKey,
                requestFingerprint);
    }

    /**
     * Đơn VNPAY mới ở {@code PENDING_PAYMENT}, {@code UNPAID}, {@code NORMAL} (FR-101, research.md D156):
     * {@code payment_deadline = now + X}, chưa có {@code confirm_deadline} (chỉ có sau khi đã trả, FR-161), giảm giá 0,
     * {@code version = 0}.
     */
    public static Order newVnpay(String orderCode, long customerId, long restaurantId, String restaurantName,
            long merchantId, Delivery delivery, OrderPricing pricing, Instant now, Instant paymentDeadline,
            String idempotencyKey, String requestFingerprint) {
        return create(PaymentMethod.VNPAY, OrderStatus.PENDING_PAYMENT, paymentDeadline, null, orderCode, customerId,
                restaurantId, restaurantName, merchantId, delivery, pricing, now, idempotencyKey,
                requestFingerprint);
    }

    /**
     * Đơn Flash Sale mới từ một lượt giữ suất (tính năng 015, research.md D228): {@code FLASH_SALE}, luôn {@code VNPAY}
     * ở {@code PENDING_PAYMENT}, {@code payment_deadline} là hạn giữ chỗ, không có khóa chống đặt trùng.
     */
    public static Order newFlashSale(String orderCode, long customerId, long restaurantId, String restaurantName,
            long merchantId, Delivery delivery, OrderPricing pricing, Instant now, Instant paymentDeadline,
            UUID reservationId) {
        Order order = create(PaymentMethod.VNPAY, OrderStatus.PENDING_PAYMENT, paymentDeadline, null, orderCode,
                customerId, restaurantId, restaurantName, merchantId, delivery, pricing, now, null, null);
        order.orderType = OrderType.FLASH_SALE;
        order.flashSaleReservationId = reservationId;
        return order;
    }

    private static Order create(PaymentMethod method, OrderStatus status, Instant paymentDeadline,
            Instant confirmDeadline, String orderCode, long customerId, long restaurantId, String restaurantName,
            long merchantId, Delivery delivery, OrderPricing pricing, Instant now, String idempotencyKey,
            String requestFingerprint) {
        Order order = new Order();
        order.orderCode = orderCode;
        order.customerId = customerId;
        order.restaurantId = restaurantId;
        order.restaurantName = restaurantName;
        order.merchantId = merchantId;
        order.orderType = OrderType.NORMAL;
        order.paymentMethod = method;
        order.status = status;
        order.paymentStatus = PaymentStatus.UNPAID;
        order.recipientName = delivery.recipientName();
        order.recipientPhone = delivery.recipientPhone();
        order.deliveryStreet = delivery.street();
        order.deliveryWard = delivery.ward();
        order.deliveryProvince = delivery.province();
        order.deliveryNote = delivery.note();
        order.subtotal = pricing.subtotal();
        order.shippingFee = pricing.shippingFee();
        order.discountAmount = pricing.discount();
        order.totalAmount = pricing.total();
        order.paymentDeadline = paymentDeadline;
        order.confirmDeadline = confirmDeadline;
        order.createdAt = now;
        order.updatedAt = now;
        order.version = 0;
        order.idempotencyKey = idempotencyKey;
        order.requestFingerprint = requestFingerprint;
        return order;
    }

    public Long getId() {
        return id;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public long getCustomerId() {
        return customerId;
    }

    public long getRestaurantId() {
        return restaurantId;
    }

    public String getRestaurantName() {
        return restaurantName;
    }

    public long getMerchantId() {
        return merchantId;
    }

    public OrderType getOrderType() {
        return orderType;
    }

    /** Mã lượt giữ của đơn Flash Sale; {@code null} với đơn thường. */
    public UUID getFlashSaleReservationId() {
        return flashSaleReservationId;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getRecipientPhone() {
        return recipientPhone;
    }

    public String getDeliveryStreet() {
        return deliveryStreet;
    }

    public String getDeliveryWard() {
        return deliveryWard;
    }

    public String getDeliveryProvince() {
        return deliveryProvince;
    }

    public String getDeliveryNote() {
        return deliveryNote;
    }

    public long getSubtotal() {
        return subtotal;
    }

    public long getShippingFee() {
        return shippingFee;
    }

    public long getDiscountAmount() {
        return discountAmount;
    }

    public long getTotalAmount() {
        return totalAmount;
    }

    public Instant getPaymentDeadline() {
        return paymentDeadline;
    }

    public Instant getConfirmDeadline() {
        return confirmDeadline;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public Instant getPreparingAt() {
        return preparingAt;
    }

    public Instant getDeliveringAt() {
        return deliveringAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public CancelReason getCancelReason() {
        return cancelReason;
    }

    public String getCancelNote() {
        return cancelNote;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public int getVersion() {
        return version;
    }

    public String getRequestFingerprint() {
        return requestFingerprint;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }
}

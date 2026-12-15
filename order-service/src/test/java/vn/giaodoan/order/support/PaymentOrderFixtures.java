package vn.giaodoan.order.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Chèn thẳng đơn mẫu có thông tin thanh toán (tính năng 011): phương thức COD hoặc VNPAY, {@code payment_status},
 * {@code payment_deadline}, {@code confirm_deadline}, {@code paid_at}, {@code version}. Bổ sung cho
 * {@link OrderFixtures} (chỉ dựng đơn COD chưa trả, giữ nguyên cho test của 008). Khớp các ràng buộc của V1: đơn
 * {@code CANCELLED} có lý do và thời điểm hủy; đơn COD không ở {@code PENDING_PAYMENT} và không có
 * {@code payment_deadline}. Mã đơn không trùng trong cả JVM test.
 */
public final class PaymentOrderFixtures {

    private static final AtomicLong CODES = new AtomicLong(System.nanoTime() % 1_000_000_000L);

    private final JdbcTemplate jdbc;

    public PaymentOrderFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Thông số của một đơn mẫu. Mặc định: đơn VNPAY {@code PENDING_PAYMENT}, {@code UNPAID}, hạn trả 10 phút. */
    public static final class Spec {
        long customerId = 501;
        long merchantId = 77;
        String paymentMethod = "VNPAY";
        String status = "PENDING_PAYMENT";
        String paymentStatus = "UNPAID";
        Instant createdAt = Instant.parse("2026-12-09T03:00:00Z");
        Instant paymentDeadline;
        boolean paymentDeadlineSet;
        Instant confirmDeadline;
        Instant paidAt;
        String cancelReason = "CUSTOMER_CANCELLED";
        int version = 0;

        public Spec customer(long id) {
            this.customerId = id;
            return this;
        }

        public Spec merchant(long id) {
            this.merchantId = id;
            return this;
        }

        public Spec cod() {
            this.paymentMethod = "COD";
            return this;
        }

        public Spec status(String status) {
            this.status = status;
            return this;
        }

        public Spec paymentStatus(String paymentStatus) {
            this.paymentStatus = paymentStatus;
            return this;
        }

        public Spec createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        /** Đặt {@code payment_deadline} (mặc định của đơn VNPAY: lúc tạo + 10 phút; đơn COD: không có). */
        public Spec paymentDeadline(Instant paymentDeadline) {
            this.paymentDeadline = paymentDeadline;
            this.paymentDeadlineSet = true;
            return this;
        }

        public Spec confirmDeadline(Instant confirmDeadline) {
            this.confirmDeadline = confirmDeadline;
            return this;
        }

        public Spec paidAt(Instant paidAt) {
            this.paidAt = paidAt;
            return this;
        }

        public Spec cancelReason(String cancelReason) {
            this.cancelReason = cancelReason;
            return this;
        }

        public Spec version(int version) {
            this.version = version;
            return this;
        }
    }

    public static Spec order() {
        return new Spec();
    }

    /** Chèn đơn, một dòng món và mốc tạo đơn; trả mã đơn nội bộ. */
    public long insert(Spec spec) {
        long unitPrice = 45_000;
        int quantity = 2;
        long subtotal = unitPrice * quantity;
        long shipping = 15_000;
        boolean cod = "COD".equals(spec.paymentMethod);
        boolean cancelled = "CANCELLED".equals(spec.status);
        Instant paymentDeadline = spec.paymentDeadlineSet ? spec.paymentDeadline
                : (cod ? null : spec.createdAt.plusSeconds(600));
        String code = "DP" + String.format("%010d", CODES.incrementAndGet());
        String initialStatus = cod ? "PENDING_CONFIRMATION" : "PENDING_PAYMENT";
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id,
                        order_type, payment_method, status, payment_status, recipient_name, recipient_phone,
                        delivery_street, delivery_ward, delivery_province, delivery_note, subtotal, shipping_fee,
                        discount_amount, total_amount, payment_deadline, confirm_deadline, paid_at, cancelled_at,
                        cancel_reason, created_at, updated_at, version, idempotency_key)
                    VALUES (?, ?, 144, 'Bún Chả Hàng Mành', ?, 'NORMAL', ?, ?, ?, 'Nguyễn Văn A', '0901234567',
                        '12 Lý Thường Kiệt', 'Phường Hàng Bài', 'Hà Nội', NULL, ?, ?, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, new String[] {"id"});
            int i = 1;
            statement.setString(i++, code);
            statement.setLong(i++, spec.customerId);
            statement.setLong(i++, spec.merchantId);
            statement.setString(i++, spec.paymentMethod);
            statement.setString(i++, spec.status);
            statement.setString(i++, spec.paymentStatus);
            statement.setLong(i++, subtotal);
            statement.setLong(i++, shipping);
            statement.setLong(i++, subtotal + shipping);
            statement.setTimestamp(i++, timestamp(paymentDeadline));
            statement.setTimestamp(i++, timestamp(spec.confirmDeadline));
            statement.setTimestamp(i++, timestamp(spec.paidAt));
            statement.setTimestamp(i++, cancelled ? Timestamp.from(spec.createdAt.plusSeconds(60)) : null);
            statement.setString(i++, cancelled ? spec.cancelReason : null);
            statement.setTimestamp(i++, Timestamp.from(spec.createdAt));
            statement.setTimestamp(i++, Timestamp.from(spec.createdAt));
            statement.setInt(i++, spec.version);
            statement.setString(i++, "payfix-" + code);
            return statement;
        }, keys);
        long id = keys.getKey().longValue();
        jdbc.update("""
                INSERT INTO order_items (order_id, dish_id, dish_name, dish_image_url, unit_price, quantity, note,
                    line_total)
                VALUES (?, 901, 'Bún chả', '/api/restaurant-service/dishes/901/image', ?, ?, 'ít hành', ?)
                """, id, unitPrice, quantity, subtotal);
        jdbc.update("""
                INSERT INTO order_status_history (order_id, from_status, to_status, actor_type, actor_id, note,
                    created_at)
                VALUES (?, NULL, ?, 'CUSTOMER', ?, NULL, ?)
                """, id, initialStatus, spec.customerId, Timestamp.from(spec.createdAt));
        return id;
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}

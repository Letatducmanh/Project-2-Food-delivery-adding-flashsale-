package vn.giaodoan.order.support;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Chèn thẳng đơn mẫu vào database cho test đọc và đổi trạng thái, khớp các ràng buộc của V1 (tổng tiền, hủy, COD). Mỗi đơn
 * một dòng món ({@code quantity} phần, giá 45 000) và phí giao 15 000; đơn {@code CANCELLED} có lý do và thời điểm hủy.
 */
public final class OrderFixtures {

    private final JdbcTemplate jdbc;
    private int sequence;

    public OrderFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Thông số của một đơn mẫu. */
    public static final class Spec {
        long customerId = 501;
        long restaurantId = 144;
        String restaurantName = "Bún Chả Hàng Mành";
        long merchantId = 77;
        String status = "PENDING_CONFIRMATION";
        Instant createdAt = Instant.parse("2026-12-07T03:00:00Z");
        Instant confirmDeadline;
        int quantity = 2;
        int version = 0;

        public Spec customer(long id) {
            this.customerId = id;
            return this;
        }

        public Spec merchant(long id) {
            this.merchantId = id;
            return this;
        }

        public Spec restaurant(long id, String name) {
            this.restaurantId = id;
            this.restaurantName = name;
            return this;
        }

        public Spec status(String status) {
            this.status = status;
            return this;
        }

        public Spec createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public Spec confirmDeadline(Instant confirmDeadline) {
            this.confirmDeadline = confirmDeadline;
            return this;
        }

        public Spec quantity(int quantity) {
            this.quantity = quantity;
            return this;
        }
    }

    public static Spec order() {
        return new Spec();
    }

    /** Chèn đơn, một dòng món và mốc tạo đơn; trả mã đơn nội bộ. */
    public long insert(Spec spec) {
        sequence++;
        long unitPrice = 45_000;
        long subtotal = unitPrice * spec.quantity;
        long shipping = 15_000;
        Instant deadline = spec.confirmDeadline != null ? spec.confirmDeadline : spec.createdAt.plusSeconds(420);
        boolean cancelled = "CANCELLED".equals(spec.status);
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id,
                        order_type, payment_method, status, payment_status, recipient_name, recipient_phone,
                        delivery_street, delivery_ward, delivery_province, delivery_note, subtotal, shipping_fee,
                        discount_amount, total_amount, confirm_deadline, cancelled_at, cancel_reason, cancel_note,
                        created_at, updated_at, version, idempotency_key)
                    VALUES (?, ?, ?, ?, ?, 'NORMAL', 'COD', ?, 'UNPAID', 'Nguyễn Văn A', '0901234567',
                        '12 Lý Thường Kiệt', 'Phường Hàng Bài', 'Hà Nội', NULL, ?, ?, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, new String[] {"id"});
            int i = 1;
            statement.setString(i++, String.format("DH991231%04d", sequence));
            statement.setLong(i++, spec.customerId);
            statement.setLong(i++, spec.restaurantId);
            statement.setString(i++, spec.restaurantName);
            statement.setLong(i++, spec.merchantId);
            statement.setString(i++, spec.status);
            statement.setLong(i++, subtotal);
            statement.setLong(i++, shipping);
            statement.setLong(i++, subtotal + shipping);
            statement.setTimestamp(i++, Timestamp.from(deadline));
            statement.setTimestamp(i++, cancelled ? Timestamp.from(spec.createdAt.plusSeconds(60)) : null);
            statement.setString(i++, cancelled ? "CUSTOMER_CANCELLED" : null);
            statement.setString(i++, null);
            statement.setTimestamp(i++, Timestamp.from(spec.createdAt));
            statement.setTimestamp(i++, Timestamp.from(spec.createdAt));
            statement.setInt(i++, spec.version);
            statement.setString(i++, "fixture-" + sequence + "-" + System.nanoTime());
            return statement;
        }, keys);
        long id = keys.getKey().longValue();
        jdbc.update("""
                INSERT INTO order_items (order_id, dish_id, dish_name, dish_image_url, unit_price, quantity, note,
                    line_total)
                VALUES (?, 901, 'Bún chả', '/api/restaurant-service/dishes/901/image', ?, ?, 'ít hành', ?)
                """, id, unitPrice, spec.quantity, subtotal);
        jdbc.update("""
                INSERT INTO order_status_history (order_id, from_status, to_status, actor_type, actor_id, note,
                    created_at)
                VALUES (?, NULL, 'PENDING_CONFIRMATION', 'CUSTOMER', ?, NULL, ?)
                """, id, spec.customerId, Timestamp.from(spec.createdAt));
        return id;
    }
}

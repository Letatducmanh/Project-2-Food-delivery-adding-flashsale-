package vn.giaodoan.order.expiry;

import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Cơ sở của các test hủy đơn quá hạn (tính năng 011, tasks.md T100–T103 và {@code OrderExpiryNonBlockingTest}). MỌI lớp
 * test hết hạn dùng chung MỘT cấu hình ({@code batch-size} và ân hạn G bên dưới) để chỉ dựng MỘT ngữ cảnh Spring: mỗi bộ
 * thuộc tính khác nhau dựng thêm một ngữ cảnh với pool kết nối riêng, và PostgreSQL dùng chung của cả JVM test chỉ cho 100
 * kết nối ("too many clients already" khi chạy cả bộ order-service). Bộ lập lịch tắt ở profile test.
 */
@TestPropertySource(properties = {"app.order.expiry.batch-size=" + OrderExpiryIntegrationTest.BATCH,
        "app.order.expiry.payment-grace=" + OrderExpiryIntegrationTest.GRACE_SECONDS + "s"})
abstract class OrderExpiryIntegrationTest extends OrderIntegrationTest {

    /** Số đơn tối đa mỗi lượt cho mỗi loại. */
    static final int BATCH = 3;
    /** Ân hạn G (giây) của {@code PAYMENT_TIMEOUT}. */
    static final int GRACE_SECONDS = 45;
}

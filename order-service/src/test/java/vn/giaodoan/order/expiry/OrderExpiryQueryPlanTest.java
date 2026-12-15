package vn.giaodoan.order.expiry;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;


/**
 * Hai truy vấn chọn đơn quá hạn có dùng chỉ mục một phần không (tasks.md T103; research.md D144, D157; data-model.md mục
 * 9). Dữ liệu thử đủ lớn: {@value #COMPLETED} đơn đã xong (đa số, không thuộc chỉ mục một phần) cùng {@value #PENDING} đơn
 * chờ thanh toán và {@value #PENDING} đơn chờ xác nhận, rồi {@code ANALYZE}.
 *
 * <p>Nếu kế hoạch cho thấy quét tuần tự thì test đỏ để ghi nhận số đo; KHÔNG thêm {@code V3} khi chưa có số đo và chưa hỏi
 * sinh viên (data-model.md mục 9).
 *
 * <ul>
 *   <li>{@code EXPLAIN} hai câu chọn đúng như research.md D157 (một dòng, {@code ORDER BY} hạn, {@code LIMIT 1},
 *       {@code FOR UPDATE SKIP LOCKED}, có và không có {@code failedIds}): đây là câu mẫu của thiết kế, T105 phải dùng đúng
 *       hình dạng ấy;
 *   <li>một lượt {@link OrderExpiryService#runOnce(Instant)} thật phải làm bộ đếm {@code idx_scan} của hai chỉ mục tăng, tức
 *       mã thật cũng đi qua hai chỉ mục đó (không chỉ câu mẫu trong test). Đây là kiểm bổ sung ngoài mô tả T103.
 * </ul>
 */
class OrderExpiryQueryPlanTest extends OrderExpiryIntegrationTest {

    static final int COMPLETED = 20_000;
    static final int PENDING = 3_000;
    private static final String PAYMENT_INDEX = "idx_orders_payment_deadline";
    private static final String CONFIRM_INDEX = "idx_orders_confirm_deadline";
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plus(Duration.ofHours(1));

    @Autowired
    OrderExpiryService service;

    @BeforeEach
    void seedLargeTable() {
        String common = "customer_id, restaurant_id, restaurant_name, merchant_id, payment_method, status,"
                + " payment_status, recipient_name, recipient_phone, delivery_street, delivery_ward, delivery_province,"
                + " subtotal, shipping_fee, discount_amount, total_amount, created_at, updated_at, version";
        // đơn đã xong: phần lớn bảng, không thuộc chỉ mục một phần nào
        jdbc.update("INSERT INTO orders (order_code, completed_at, " + common + ") SELECT 'XC' || lpad(g::text, 10, '0'),"
                + " timestamptz '2026-12-01 00:00:00+00', 500 + g % 5000, 144, 'Quán', 77, 'COD', 'COMPLETED', 'PAID',"
                + " 'A', '0901234567', 'S', 'W', 'P', 90000, 15000, 0, 105000, timestamptz '2026-12-01 00:00:00+00',"
                + " timestamptz '2026-12-01 00:00:00+00', 1 FROM generate_series(1, " + COMPLETED + ") g");
        // đơn VNPAY chờ thanh toán: hạn trải đều quanh NOW (một nửa đã quá hạn)
        jdbc.update("INSERT INTO orders (order_code, payment_deadline, " + common + ") SELECT 'XP' || lpad(g::text, 10, '0'),"
                + " timestamptz '2026-12-09 03:00:00+00' + (g * 2) * interval '1 second', 500 + g % 5000, 144, 'Quán', 77,"
                + " 'VNPAY', 'PENDING_PAYMENT', 'UNPAID', 'A', '0901234567', 'S', 'W', 'P', 90000, 15000, 0, 105000,"
                + " timestamptz '2026-12-09 03:00:00+00', timestamptz '2026-12-09 03:00:00+00', 0"
                + " FROM generate_series(1, " + PENDING + ") g");
        // đơn COD chờ quán xác nhận
        jdbc.update("INSERT INTO orders (order_code, confirm_deadline, " + common + ") SELECT 'XQ' || lpad(g::text, 10, '0'),"
                + " timestamptz '2026-12-09 03:00:00+00' + (g * 2) * interval '1 second', 500 + g % 5000, 144, 'Quán', 77,"
                + " 'COD', 'PENDING_CONFIRMATION', 'UNPAID', 'A', '0901234567', 'S', 'W', 'P', 90000, 15000, 0, 105000,"
                + " timestamptz '2026-12-09 03:00:00+00', timestamptz '2026-12-09 03:00:00+00', 0"
                + " FROM generate_series(1, " + PENDING + ") g");
        jdbc.execute("ANALYZE orders");
    }

    private List<String> plan(String select) {
        return jdbc.queryForList("EXPLAIN " + select, String.class);
    }

    private static String selectOverdue(String status, String deadlineColumn, Instant threshold, String failedIds) {
        return "SELECT id FROM orders WHERE status = '" + status + "' AND " + deadlineColumn + " <= timestamptz '"
                + threshold + "' AND id <> ALL(" + failedIds + "::bigint[]) ORDER BY " + deadlineColumn
                + " LIMIT 1 FOR UPDATE SKIP LOCKED";
    }

    private void assertUsesIndexWithoutSequentialScan(List<String> plan, String index) {
        String text = String.join("\n", plan);
        assertThat(text).as("kế hoạch:\n%s", text).contains(index).doesNotContain("Seq Scan");
        System.out.println("[011] Kế hoạch dùng " + index + ":\n" + text);
    }

    // ------------------------------------------------------------------ câu mẫu của thiết kế (D157)

    @Test
    void thePaymentDeadlineSelectionUsesItsPartialIndex() {
        Instant threshold = NOW.minusSeconds(10);
        assertUsesIndexWithoutSequentialScan(
                plan(selectOverdue("PENDING_PAYMENT", "payment_deadline", threshold, "'{}'")), PAYMENT_INDEX);
        assertUsesIndexWithoutSequentialScan(
                plan(selectOverdue("PENDING_PAYMENT", "payment_deadline", threshold, "ARRAY[1,2,3]")), PAYMENT_INDEX);
    }

    @Test
    void theConfirmDeadlineSelectionUsesItsPartialIndex() {
        assertUsesIndexWithoutSequentialScan(
                plan(selectOverdue("PENDING_CONFIRMATION", "confirm_deadline", NOW, "'{}'")), CONFIRM_INDEX);
        assertUsesIndexWithoutSequentialScan(
                plan(selectOverdue("PENDING_CONFIRMATION", "confirm_deadline", NOW, "ARRAY[1,2,3]")), CONFIRM_INDEX);
    }

    // ------------------------------------------------------------------ mã thật (kiểm bổ sung)

    @Test
    void aRealSweepReadsTheOverdueOrdersThroughBothPartialIndexes() throws Exception {
        long paymentBefore = scans(PAYMENT_INDEX);
        long confirmBefore = scans(CONFIRM_INDEX);

        clock.setInstant(NOW);
        service.runOnce(NOW);

        // bộ đếm thống kê của PostgreSQL được đẩy lên trễ (tối đa vài giây): chờ có giới hạn
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while ((scans(PAYMENT_INDEX) <= paymentBefore || scans(CONFIRM_INDEX) <= confirmBefore)
                && System.nanoTime() < deadline) {
            Thread.sleep(250);
        }
        assertThat(scans(PAYMENT_INDEX)).as("idx_scan của %s", PAYMENT_INDEX).isGreaterThan(paymentBefore);
        assertThat(scans(CONFIRM_INDEX)).as("idx_scan của %s", CONFIRM_INDEX).isGreaterThan(confirmBefore);
    }

    private long scans(String index) {
        Long scans = jdbc.queryForObject("SELECT idx_scan FROM pg_stat_user_indexes WHERE indexrelname = ?", Long.class,
                index);
        return scans == null ? 0 : scans;
    }
}

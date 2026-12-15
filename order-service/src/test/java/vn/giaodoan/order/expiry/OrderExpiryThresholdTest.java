package vn.giaodoan.order.expiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Ngưỡng hủy đơn quá hạn (tasks.md T100; spec SC-006, FR-301–FR-303, FR-306; research.md D157), gọi trực tiếp
 * {@link OrderExpiryService#runOnce(Instant)} với {@code MutableClock} (bộ lập lịch tắt ở profile test).
 *
 * <p>Ân hạn G đặt tường minh {@value #GRACE_SECONDS} giây để test không phụ thuộc giá trị mặc định. Đơn
 * {@code PENDING_PAYMENT} bị hủy {@code PAYMENT_TIMEOUT} khi {@code now >= payment_deadline + G}; đơn
 * {@code PENDING_CONFIRMATION} (COD và VNPAY đã trả) bị hủy {@code CONFIRMATION_TIMEOUT} khi
 * {@code now >= confirm_deadline}, KHÔNG có ân hạn. Hạn lấy từ dòng đơn, không tính lại từ cấu hình.
 */
class OrderExpiryThresholdTest extends OrderExpiryIntegrationTest {

    private static final Duration GRACE = Duration.ofSeconds(GRACE_SECONDS);
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    /** Hạn thanh toán và hạn xác nhận mặc định của đơn mẫu. */
    private static final Instant DEADLINE = T0.plusSeconds(600);

    @Autowired
    OrderExpiryService service;

    private PaymentOrderFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new PaymentOrderFixtures(jdbc);
    }

    // ------------------------------------------------------------------ dựng đơn

    private long unpaidVnpay(Instant paymentDeadline) {
        return fixtures.insert(PaymentOrderFixtures.order().createdAt(T0).paymentDeadline(paymentDeadline));
    }

    private long codAwaitingConfirmation(Instant confirmDeadline) {
        return fixtures.insert(PaymentOrderFixtures.order().cod().status("PENDING_CONFIRMATION").createdAt(T0)
                .confirmDeadline(confirmDeadline));
    }

    /** Đơn VNPAY đã trả: {@code PENDING_CONFIRMATION}, {@code PAID}; {@code payment_deadline} vẫn còn trên dòng đơn. */
    private long paidVnpay(Instant paymentDeadline, Instant confirmDeadline) {
        return fixtures.insert(PaymentOrderFixtures.order().status("PENDING_CONFIRMATION").paymentStatus("PAID")
                .createdAt(T0).paymentDeadline(paymentDeadline).paidAt(T0.plusSeconds(120))
                .confirmDeadline(confirmDeadline));
    }

    private void run(Instant now) {
        clock.setInstant(now);
        service.runOnce(now);
    }

    // ------------------------------------------------------------------ đọc kết quả

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    private int historyCount(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?", Integer.class, id);
    }

    private List<Map<String, Object>> outbox(long id) {
        return jdbc.queryForList("SELECT event_type, topic, payload::text AS payload FROM outbox_events"
                + " WHERE aggregate_id = ?", Long.toString(id));
    }

    private Instant instant(long id, String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM orders WHERE id = ?", Instant.class, id);
    }

    /** Đơn không bị đụng: dòng đơn y nguyên (kể cả version, updated_at), không thêm lịch sử, không có sự kiện. */
    private void assertUntouched(long id, Map<String, Object> before, int historyBefore) {
        assertThat(row(id)).isEqualTo(before);
        assertThat(historyCount(id)).isEqualTo(historyBefore);
        assertThat(outbox(id)).isEmpty();
    }

    private void assertCancelled(long id, String reason, String paymentStatus, Instant now) {
        assertThat(row(id)).containsEntry("status", "CANCELLED").containsEntry("cancel_reason", reason)
                .containsEntry("payment_status", paymentStatus).containsEntry("version", 1);
        assertThat(instant(id, "cancelled_at")).isEqualTo(now);
        assertThat(instant(id, "updated_at")).isEqualTo(now);
    }

    // ------------------------------------------------------------------ PAYMENT_TIMEOUT: payment_deadline + G

    /** Lệch (mili-giây) so với {@code payment_deadline}: đúng hạn, sát ngưỡng {@code + G} hai phía. */
    @ParameterizedTest(name = "now = payment_deadline + {0} ms -> bị hủy: {1}")
    @CsvSource({
            "0,      false",   // đúng hạn: còn trong ân hạn G
            "44999,  false",   // ngưỡng - 1 ms
            "45000,  true",    // đúng ngưỡng: hủy
            "45001,  true"     // ngưỡng + 1 ms
    })
    void paymentTimeoutCancelsFromPaymentDeadlinePlusGraceInclusive(long offsetMillis, boolean cancelled) {
        long id = unpaidVnpay(DEADLINE);
        Map<String, Object> before = row(id);
        int historyBefore = historyCount(id);
        Instant now = DEADLINE.plusMillis(offsetMillis);

        run(now);

        if (cancelled) {
            assertCancelled(id, "PAYMENT_TIMEOUT", "UNPAID", now);
        } else {
            assertUntouched(id, before, historyBefore);
        }
    }

    @Test
    void theGraceIsTakenFromConfigurationNotHardCodedAndOnlyThatLongIsWaited() {
        // G = 45 s: ngưỡng là deadline + 45 s, không phải + 30 s (mặc định) và không phải + 0
        long id = unpaidVnpay(DEADLINE);
        Map<String, Object> before = row(id);
        int historyBefore = historyCount(id);

        run(DEADLINE.plus(GRACE).minusSeconds(15));

        assertUntouched(id, before, historyBefore);
    }

    // ------------------------------------------------------------------ CONFIRMATION_TIMEOUT: confirm_deadline, không ân hạn

    @ParameterizedTest(name = "{0}: now = confirm_deadline + {1} ms -> bị hủy: {2}")
    @CsvSource({
            "COD,    -1,  false",
            "COD,     0,  true",
            "COD,     1,  true",
            "VNPAY,  -1,  false",
            "VNPAY,   0,  true",
            "VNPAY,   1,  true"
    })
    void confirmationTimeoutCancelsFromConfirmDeadlineWithoutGraceInclusive(String method, long offsetMillis,
            boolean cancelled) {
        // đơn VNPAY đã trả có payment_deadline đã qua từ lâu: không được dùng nó, cũng không cộng G
        long id = "COD".equals(method) ? codAwaitingConfirmation(DEADLINE)
                : paidVnpay(T0.plusSeconds(300), DEADLINE);
        Map<String, Object> before = row(id);
        int historyBefore = historyCount(id);
        Instant now = DEADLINE.plusMillis(offsetMillis);

        run(now);

        if (cancelled) {
            assertCancelled(id, "CONFIRMATION_TIMEOUT", "COD".equals(method) ? "UNPAID" : "PAID", now);
        } else {
            assertUntouched(id, before, historyBefore);
        }
    }

    // ------------------------------------------------------------------ hạn lưu trên đơn, không tính lại từ cấu hình

    @Test
    void paymentDeadlineComesFromTheOrderRowNotRecomputedFromConfiguration() {
        // cấu hình X = 10 phút (tạo đơn + 600 s); hai đơn tạo cùng lúc nhưng hạn lưu khác X
        long shorter = unpaidVnpay(T0.plusSeconds(120));
        long longer = unpaidVnpay(T0.plus(Duration.ofHours(2)));
        Map<String, Object> longerBefore = row(longer);
        int longerHistory = historyCount(longer);
        // sau hạn của đơn ngắn + G nhưng trước created_at + X: tính lại từ cấu hình thì đơn ngắn chưa bị hủy
        Instant now = T0.plusSeconds(120).plus(GRACE);

        run(now);

        assertCancelled(shorter, "PAYMENT_TIMEOUT", "UNPAID", now);
        assertUntouched(longer, longerBefore, longerHistory);
        // sau created_at + X + G: tính lại từ cấu hình thì đơn dài đã bị hủy, theo hạn lưu thì chưa
        run(T0.plusSeconds(600).plus(GRACE).plusSeconds(60));
        assertUntouched(longer, longerBefore, longerHistory);
    }

    @Test
    void confirmDeadlineComesFromTheOrderRowNotRecomputedFromConfiguration() {
        // cấu hình Y = 7 phút (vào PENDING_CONFIRMATION + 420 s)
        long shorter = codAwaitingConfirmation(T0.plusSeconds(60));
        long longer = codAwaitingConfirmation(T0.plus(Duration.ofHours(1)));
        Map<String, Object> longerBefore = row(longer);
        int longerHistory = historyCount(longer);
        Instant now = T0.plusSeconds(60);

        run(now);

        assertCancelled(shorter, "CONFIRMATION_TIMEOUT", "UNPAID", now);
        assertUntouched(longer, longerBefore, longerHistory);
        run(T0.plusSeconds(420).plusSeconds(60));
        assertUntouched(longer, longerBefore, longerHistory);
    }

    // ------------------------------------------------------------------ đơn không được đụng

    @Test
    void aPaidVnpayOrderWhosePaymentDeadlineHasPassedIsNotCancelledAsPaymentTimeout() {
        // "vừa trả": đã sang PENDING_CONFIRMATION; payment_deadline cũ còn trên đơn nhưng hạn xác nhận chưa tới
        long id = paidVnpay(T0.plusSeconds(300), T0.plus(Duration.ofHours(1)));
        Map<String, Object> before = row(id);
        int historyBefore = historyCount(id);

        run(T0.plus(Duration.ofMinutes(30)));

        assertUntouched(id, before, historyBefore);
    }

    @ParameterizedTest(name = "đơn {0} đã qua mọi hạn vẫn không bị đụng")
    @ValueSource(strings = {"CONFIRMED", "PREPARING", "DELIVERING", "COMPLETED", "CANCELLED"})
    void ordersThatAlreadyMovedOnAreNeitherTouchedNorAnError(String status) {
        long cod = fixtures.insert(PaymentOrderFixtures.order().cod().status(status).createdAt(T0)
                .confirmDeadline(T0.plusSeconds(60)));
        long vnpay = fixtures.insert(PaymentOrderFixtures.order().status(status).paymentStatus("PAID").createdAt(T0)
                .paymentDeadline(T0.plusSeconds(60)).confirmDeadline(T0.plusSeconds(60)));
        Map<String, Object> codBefore = row(cod);
        Map<String, Object> vnpayBefore = row(vnpay);
        int codHistory = historyCount(cod);
        int vnpayHistory = historyCount(vnpay);

        assertThatCode(() -> run(T0.plus(Duration.ofDays(1)))).doesNotThrowAnyException();

        assertUntouched(cod, codBefore, codHistory);
        assertUntouched(vnpay, vnpayBefore, vnpayHistory);
    }

    @Test
    void noOverdueOrdersMeansNoChangeAndNoError() {
        long fresh = unpaidVnpay(DEADLINE);
        long freshCod = codAwaitingConfirmation(DEADLINE);
        Map<String, Object> freshBefore = row(fresh);
        Map<String, Object> codBefore = row(freshCod);

        assertThatCode(() -> run(T0.plusSeconds(60))).doesNotThrowAnyException();

        assertUntouched(fresh, freshBefore, 1);
        assertUntouched(freshCod, codBefore, 1);
    }

    // ------------------------------------------------------------------ hệ quả của một lần hủy

    @Test
    void paymentTimeoutWritesASystemHistoryEntryAndOneOrderCancelledEvent() {
        long id = unpaidVnpay(DEADLINE);
        Instant now = DEADLINE.plus(GRACE);

        run(now);

        assertCancelled(id, "PAYMENT_TIMEOUT", "UNPAID", now);
        Map<String, Object> entry = jdbc.queryForMap("SELECT from_status, to_status, actor_type, actor_id, note,"
                + " created_at FROM order_status_history WHERE order_id = ? AND from_status IS NOT NULL", id);
        assertThat(entry).containsEntry("from_status", "PENDING_PAYMENT").containsEntry("to_status", "CANCELLED")
                .containsEntry("actor_type", "SYSTEM").containsEntry("actor_id", null)
                .containsEntry("note", "Quá hạn thanh toán");
        assertThat(historyCount(id)).isEqualTo(2);

        List<Map<String, Object>> events = outbox(id);
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).containsEntry("event_type", "OrderCancelled").containsEntry("topic", "order-events");
        JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("eventType").asString()).isEqualTo("OrderCancelled");
        assertThat(payload.get("orderId").asLong()).isEqualTo(id);
        assertThat(payload.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(payload.get("cancelReason").asString()).isEqualTo("PAYMENT_TIMEOUT");
        assertThat(payload.get("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
    }

    @Test
    void confirmationTimeoutOfACodOrderCarriesReasonAndUnpaidStatus() {
        long id = codAwaitingConfirmation(DEADLINE);

        run(DEADLINE);

        assertCancelled(id, "CONFIRMATION_TIMEOUT", "UNPAID", DEADLINE);
        Map<String, Object> entry = jdbc.queryForMap("SELECT from_status, to_status, actor_type, actor_id, note"
                + " FROM order_status_history WHERE order_id = ? AND from_status IS NOT NULL", id);
        assertThat(entry).containsEntry("from_status", "PENDING_CONFIRMATION").containsEntry("to_status", "CANCELLED")
                .containsEntry("actor_type", "SYSTEM").containsEntry("actor_id", null)
                .containsEntry("note", "Quán không xác nhận kịp");
        List<Map<String, Object>> events = outbox(id);
        assertThat(events).hasSize(1);
        JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("cancelReason").asString()).isEqualTo("CONFIRMATION_TIMEOUT");
        assertThat(payload.get("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("COD");
    }

    @Test
    void confirmationTimeoutOfAPaidVnpayOrderEmitsOrderCancelledWithPaidSoThatPaymentServiceRefunds() {
        // FR-306: không có đường hoàn riêng ở bộ lập lịch; sự kiện mang paymentStatus PAID để payment-service hoàn tiền
        long id = paidVnpay(T0.plusSeconds(300), DEADLINE);

        run(DEADLINE);

        assertThat(row(id)).containsEntry("status", "CANCELLED").containsEntry("cancel_reason", "CONFIRMATION_TIMEOUT")
                .containsEntry("payment_status", "PAID");
        List<Map<String, Object>> events = outbox(id);
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).containsEntry("event_type", "OrderCancelled");
        JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("cancelReason").asString()).isEqualTo("CONFIRMATION_TIMEOUT");
        assertThat(payload.get("paymentStatus").asString()).isEqualTo("PAID");
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(payload.get("totalAmount").asLong()).isEqualTo(105_000L);
    }

    @Test
    void bothKindsOfOverdueOrderAreCancelledInOneRunWithTheirOwnReasons() {
        long unpaid = unpaidVnpay(DEADLINE);
        long cod = codAwaitingConfirmation(DEADLINE);
        long paid = paidVnpay(T0.plusSeconds(300), DEADLINE);
        Instant now = DEADLINE.plus(GRACE);

        run(now);

        assertCancelled(unpaid, "PAYMENT_TIMEOUT", "UNPAID", now);
        assertCancelled(cod, "CONFIRMATION_TIMEOUT", "UNPAID", now);
        assertCancelled(paid, "CONFIRMATION_TIMEOUT", "PAID", now);
    }

    @Test
    void aSecondRunDoesNotCancelTheSameOrderAgain() {
        long id = unpaidVnpay(DEADLINE);
        Instant now = DEADLINE.plus(GRACE);
        run(now);
        assertCancelled(id, "PAYMENT_TIMEOUT", "UNPAID", now);
        Map<String, Object> afterFirst = row(id);

        run(now.plusSeconds(10));
        run(now.plusSeconds(20));

        assertThat(row(id)).isEqualTo(afterFirst);
        assertThat(historyCount(id)).isEqualTo(2);
        assertThat(outbox(id)).hasSize(1);
    }
}

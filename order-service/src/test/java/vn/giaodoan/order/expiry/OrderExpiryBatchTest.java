package vn.giaodoan.order.expiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Lô và giao dịch riêng từng đơn của bộ hủy đơn quá hạn (tasks.md T101; spec FR-304, FR-305, FR-307; research.md D157).
 * {@code batch-size} đặt tường minh là {@value #BATCH}: mỗi lượt {@code runOnce} xử lý tối đa {@value #BATCH} đơn CHO MỖI
 * loại ({@code PENDING_PAYMENT} và {@code PENDING_CONFIRMATION}), hạn sớm nhất trước; phần còn lại để lượt sau.
 *
 * <p>Một đơn lỗi được dựng bằng trigger của PostgreSQL chặn ghi {@code outbox_events} của đúng đơn đó: lúc ấy cập nhật đơn
 * và dòng lịch sử của đơn đã chạy xong, nên đơn còn nguyên chỉ khi giao dịch RIÊNG của đơn đó đã rollback. Lượt vẫn phải
 * hủy các đơn khác và kết thúc (đơn lỗi vào {@code failedIds}, không bị chọn lại trong cùng lượt).
 *
 * <p>Nhật ký (FR-307) bắt ở logger của gói {@code vn.giaodoan.order.expiry}: một dòng tóm tắt có số đơn đã hủy theo từng lý
 * do (chấp nhận {@code PAYMENT_TIMEOUT=2}, {@code PAYMENT_TIMEOUT: 2} hoặc {@code 2 PAYMENT_TIMEOUT}...) và, với đơn lỗi, một
 * dòng mức WARN trở lên có mã đơn (id hoặc mã hiển thị) cùng lý do.
 */
class OrderExpiryBatchTest extends OrderExpiryIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant BASE = T0.plusSeconds(600);
    /** Sau mọi hạn của test này (kể cả ân hạn). */
    private static final Instant NOW = BASE.plus(Duration.ofHours(1));
    private static final String FAIL_TRIGGER = "expiry_test_fail_trg";
    private static final String FAIL_FUNCTION = "expiry_test_fail";
    private static final String FAIL_MESSAGE = "expiry-test-boom";

    @Autowired
    OrderExpiryService service;

    private PaymentOrderFixtures fixtures;
    private ListAppender<ILoggingEvent> logs;
    private Logger expiryLogger;
    private Level previousLevel;

    @BeforeEach
    void setUp() {
        fixtures = new PaymentOrderFixtures(jdbc);
        expiryLogger = (Logger) LoggerFactory.getLogger("vn.giaodoan.order.expiry");
        previousLevel = expiryLogger.getLevel();
        expiryLogger.setLevel(Level.INFO);
        logs = new ListAppender<>();
        logs.start();
        expiryLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        expiryLogger.detachAppender(logs);
        expiryLogger.setLevel(previousLevel);
        dropFailure();
    }

    // ------------------------------------------------------------------ dựng đơn

    /** Đơn VNPAY chưa trả, hạn thanh toán {@code BASE + offsetSeconds}. */
    private long unpaid(long offsetSeconds) {
        return fixtures.insert(PaymentOrderFixtures.order().createdAt(T0).paymentDeadline(BASE.plusSeconds(offsetSeconds)));
    }

    /** Đơn COD chờ quán, hạn xác nhận {@code BASE + offsetSeconds}. */
    private long awaitingConfirmation(long offsetSeconds) {
        return fixtures.insert(PaymentOrderFixtures.order().cod().status("PENDING_CONFIRMATION").createdAt(T0)
                .confirmDeadline(BASE.plusSeconds(offsetSeconds)));
    }

    private void run() {
        clock.setInstant(NOW);
        service.runOnce(NOW);
    }

    // ------------------------------------------------------------------ đọc kết quả

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id);
    }

    private List<Long> cancelledAmong(List<Long> ids) {
        return ids.stream().filter(id -> "CANCELLED".equals(status(id))).toList();
    }

    private int cancelledEvents(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = 'OrderCancelled'", Integer.class, Long.toString(id));
    }

    private int historyCount(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?", Integer.class, id);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    // ------------------------------------------------------------------ mỗi lượt tối đa batch-size mỗi loại

    @Test
    void eachRunCancelsAtMostBatchSizeOrdersPerKindEarliestDeadlineFirstAndLeavesTheRestForTheNextRun() {
        // 7 đơn chưa trả và 5 đơn chờ xác nhận, chèn theo thứ tự hạn GIẢM dần: chọn theo hạn sớm nhất, không theo mã đơn
        List<Long> unpaid = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            unpaid.add(unpaid((6 - i) * 10L));
        }
        List<Long> confirm = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            confirm.add(awaitingConfirmation((4 - i) * 10L));
        }

        run();
        assertThat(cancelledAmong(unpaid)).containsExactlyInAnyOrder(unpaid.get(6), unpaid.get(5), unpaid.get(4));
        assertThat(cancelledAmong(confirm)).containsExactlyInAnyOrder(confirm.get(4), confirm.get(3), confirm.get(2));

        run();
        assertThat(cancelledAmong(unpaid)).hasSize(6).doesNotContain(unpaid.get(0));
        assertThat(cancelledAmong(confirm)).containsExactlyInAnyOrderElementsOf(confirm);

        run();
        assertThat(cancelledAmong(unpaid)).containsExactlyInAnyOrderElementsOf(unpaid);
        assertThat(cancelledAmong(confirm)).containsExactlyInAnyOrderElementsOf(confirm);

        // mỗi đơn đúng một OrderCancelled, kể cả đơn nằm qua nhiều lượt
        for (long id : unpaid) {
            assertThat(cancelledEvents(id)).as("OrderCancelled của đơn %s", id).isEqualTo(1);
        }
        for (long id : confirm) {
            assertThat(cancelledEvents(id)).as("OrderCancelled của đơn %s", id).isEqualTo(1);
        }
    }

    @Test
    void theBatchLimitIsPerKindNotShared() {
        // loại nào cũng đủ đơn: một lượt hủy BATCH đơn mỗi loại, tức 2 × BATCH đơn, không phải BATCH đơn tổng
        List<Long> unpaid = new ArrayList<>();
        List<Long> confirm = new ArrayList<>();
        for (int i = 0; i < BATCH + 2; i++) {
            unpaid.add(unpaid(i));
            confirm.add(awaitingConfirmation(i));
        }

        run();

        assertThat(cancelledAmong(unpaid)).hasSize(BATCH);
        assertThat(cancelledAmong(confirm)).hasSize(BATCH);
    }

    // ------------------------------------------------------------------ mỗi đơn một giao dịch

    @Test
    void aFailingOrderRollsBackAloneAndEveryOtherOrderIsStillCancelled() {
        long first = unpaid(0);
        long failing = unpaid(10);
        long last = unpaid(20);
        long confirmA = awaitingConfirmation(0);
        long confirmB = awaitingConfirmation(10);
        failOutboxWriteOf(failing);
        Map<String, Object> failingBefore = row(failing);

        // lượt phải kết thúc (đơn lỗi không bị chọn lại mãi trong cùng lượt) và không ném lỗi ra ngoài
        assertTimeoutPreemptively(Duration.ofSeconds(30), this::run);

        assertThat(status(first)).isEqualTo("CANCELLED");
        assertThat(status(last)).isEqualTo("CANCELLED");
        assertThat(status(confirmA)).isEqualTo("CANCELLED");
        assertThat(status(confirmB)).isEqualTo("CANCELLED");
        // đơn lỗi: cập nhật đơn và dòng lịch sử đã chạy trong giao dịch riêng của nó rồi rollback cùng nhau
        assertThat(row(failing)).isEqualTo(failingBefore);
        assertThat(historyCount(failing)).isEqualTo(1);
        assertThat(cancelledEvents(failing)).isZero();
        for (long id : List.of(first, last, confirmA, confirmB)) {
            assertThat(cancelledEvents(id)).isEqualTo(1);
            assertThat(historyCount(id)).isEqualTo(2);
        }
    }

    @Test
    void aFailedOrderIsNotRememberedAcrossRunsSoTheNextRunCancelsItOnceTheCauseIsGone() {
        long failing = unpaid(0);
        long other = unpaid(10);
        failOutboxWriteOf(failing);
        assertTimeoutPreemptively(Duration.ofSeconds(30), this::run);
        assertThat(status(failing)).isEqualTo("PENDING_PAYMENT");
        assertThat(status(other)).isEqualTo("CANCELLED");

        dropFailure();
        run();

        assertThat(status(failing)).isEqualTo("CANCELLED");
        assertThat(cancelledEvents(failing)).isEqualTo(1);
        assertThat(cancelledEvents(other)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ nhật ký (FR-307)

    @Test
    void theRunLogStatesHowManyOrdersWereCancelledPerReason() {
        unpaid(0);
        unpaid(10);
        awaitingConfirmation(0);
        awaitingConfirmation(10);
        awaitingConfirmation(20);

        run();

        String log = joined(logs.list.stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.INFO)).toList());
        assertThat(mentionsCount(log, "PAYMENT_TIMEOUT", 2)).as("nhật ký: %s", log).isTrue();
        assertThat(mentionsCount(log, "CONFIRMATION_TIMEOUT", 3)).as("nhật ký: %s", log).isTrue();
    }

    @Test
    void aFailedOrderIsLoggedWithItsIdOrCodeAndTheReasonAtWarnOrAbove() {
        long failing = unpaid(0);
        unpaid(10);
        String code = jdbc.queryForObject("SELECT order_code FROM orders WHERE id = ?", String.class, failing);
        failOutboxWriteOf(failing);

        assertTimeoutPreemptively(Duration.ofSeconds(30), this::run);

        List<ILoggingEvent> problems = logs.list.stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.WARN))
                .toList();
        assertThat(problems).as("phải có nhật ký lỗi cho đơn lỗi").isNotEmpty();
        String text = joined(problems);
        assertThat(text).as("nhật ký lỗi phải nêu mã đơn").satisfiesAnyOf(
                t -> assertThat(t).containsPattern("(?<!\\d)" + failing + "(?!\\d)"), t -> assertThat(t).contains(code));
        assertThat(text).as("nhật ký lỗi phải nêu lý do").contains(FAIL_MESSAGE);
    }

    // ------------------------------------------------------------------ hỗ trợ

    /** Chặn ghi {@code outbox_events} của đơn {@code id}: bước ghi OrderCancelled của đơn này sẽ lỗi. */
    private void failOutboxWriteOf(long id) {
        jdbc.execute("CREATE OR REPLACE FUNCTION " + FAIL_FUNCTION + "() RETURNS trigger AS $$ BEGIN"
                + " RAISE EXCEPTION '" + FAIL_MESSAGE + "'; END $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER " + FAIL_TRIGGER + " BEFORE INSERT ON outbox_events FOR EACH ROW"
                + " WHEN (NEW.aggregate_id = '" + id + "') EXECUTE FUNCTION " + FAIL_FUNCTION + "()");
    }

    private void dropFailure() {
        jdbc.execute("DROP TRIGGER IF EXISTS " + FAIL_TRIGGER + " ON outbox_events");
        jdbc.execute("DROP FUNCTION IF EXISTS " + FAIL_FUNCTION + "()");
    }

    private static String joined(List<ILoggingEvent> events) {
        StringBuilder text = new StringBuilder();
        for (ILoggingEvent event : events) {
            text.append(event.getFormattedMessage()).append('\n');
            for (IThrowableProxy t = event.getThrowableProxy(); t != null; t = t.getCause()) {
                text.append(t.getMessage()).append('\n');
            }
        }
        return text.toString();
    }

    /** Có chỗ nêu {@code reason} liền với đúng số {@code n} (số trước hoặc sau tên lý do, cách nhau tối đa 12 ký tự không phải số). */
    private static boolean mentionsCount(String log, String reason, int n) {
        Pattern after = Pattern.compile(reason + "[^\\d\\n]{0,12}(?<!\\d)" + n + "(?!\\d)");
        Pattern before = Pattern.compile("(?<!\\d)" + n + "(?!\\d)[^\\d\\n]{0,12}" + reason);
        return after.matcher(log).find() || before.matcher(log).find();
    }
}

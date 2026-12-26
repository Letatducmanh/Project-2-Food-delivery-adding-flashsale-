package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.order.config.FlashSaleOrderProperties;
import vn.giaodoan.order.order.OrderItemRepository;
import vn.giaodoan.order.order.OrderRepository;
import vn.giaodoan.order.order.OrderStatusHistoryRepository;
import vn.giaodoan.order.outbox.OrderEventWriter;
import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Chặn thời gian của giao dịch ghi đơn (tính năng 015, T010; D225 bước 11, 12; D226). Bộ ghi được dựng riêng với đồng hồ
 * của test: lần đọc đầu là kiểm hạn (bước 10), lần đọc thứ hai là kiểm ngân sách (bước 12).
 */
class FlashSaleOrderTimeBudgetTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Duration BUDGET = Duration.ofSeconds(10);

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private OrderRepository orders;
    @Autowired
    private OrderItemRepository items;
    @Autowired
    private OrderStatusHistoryRepository history;
    @Autowired
    private OrderEventWriter events;
    @Autowired
    private FlashSaleOrderProperties properties;
    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
    }

    /** Đồng hồ: lần đọc đầu trả {@link #NOW}; lần sau chạy {@code atCheck} (trong giao dịch) rồi trả giờ của nó. */
    private static Clock steppingClock(Supplier<Instant> atCheck) {
        return new Clock() {
            private int reads;

            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Instant instant() {
                return reads++ == 0 ? NOW : atCheck.get();
            }
        };
    }

    private FlashSaleOrderWriter writer(Clock clock) {
        return new FlashSaleOrderWriter(entityManager, orders, items, history, events, properties, clock);
    }

    private static FlashSaleReservedEvent event(FlashSaleEventFixtures fixtures) {
        return FlashSaleReservedEvent.from(EventEnvelope.parse(FlashSaleEventFixtures.TOPIC, fixtures.json(),
                JsonMapper.builder().build()));
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private Map<String, Object> settings() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("pid", jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
        for (String name : new String[] {"lock_timeout", "statement_timeout",
                "idle_in_transaction_session_timeout"}) {
            values.put(name, jdbc.queryForObject("SELECT current_setting(?)", String.class, name));
        }
        return values;
    }

    @Test
    void theThreeLimitsApplyInsideTheTransactionOnlyAndAreGoneInTheNextOneOnTheSameConnection() {
        Map<String, Object> inside = new LinkedHashMap<>();
        FlashSaleOrderWriter writer = writer(steppingClock(() -> {
            inside.putAll(settings());
            return NOW;
        }));

        transaction.executeWithoutResult(
                status -> writer.write(event(FlashSaleEventFixtures.reserved()), "DH2612250001", 15_000));
        Map<String, Object> after = transaction.execute(status -> settings());

        assertThat(inside).containsEntry("lock_timeout", "3s").containsEntry("statement_timeout", "5s")
                .containsEntry("idle_in_transaction_session_timeout", "5s");
        assertThat(after.get("pid")).as("cùng kết nối").isEqualTo(inside.get("pid"));
        assertThat(after).containsEntry("lock_timeout", "0").containsEntry("statement_timeout", "0")
                .containsEntry("idle_in_transaction_session_timeout", "0");
    }

    @Test
    void everythingIsAlreadyFlushedWhenTheBudgetIsChecked() {
        Map<String, Long> seen = new LinkedHashMap<>();
        FlashSaleOrderWriter writer = writer(steppingClock(() -> {
            for (String table : new String[] {"orders", "order_items", "order_status_history", "outbox_events"}) {
                seen.put(table, count(table));
            }
            return NOW;
        }));

        transaction.executeWithoutResult(
                status -> writer.write(event(FlashSaleEventFixtures.reserved()), "DH2612250001", 15_000));

        assertThat(seen).containsEntry("orders", 1L).containsEntry("order_items", 1L)
                .containsEntry("order_status_history", 1L).containsEntry("outbox_events", 1L);
    }

    @Test
    void usingExactlyTheWholeBudgetStillCommits() {
        FlashSaleOrderWriter writer = writer(steppingClock(() -> NOW.plus(BUDGET)));

        transaction.executeWithoutResult(
                status -> writer.write(event(FlashSaleEventFixtures.reserved()), "DH2612250001", 15_000));

        assertThat(count("orders")).isEqualTo(1);
    }

    @Test
    void goingOverTheBudgetRollsEverythingBackIncludingTheProcessedMark() {
        FlashSaleEventFixtures fixtures = FlashSaleEventFixtures.reserved();
        FlashSaleOrderWriter writer = writer(steppingClock(() -> NOW.plus(BUDGET).plusMillis(1)));

        assertThatThrownBy(() -> processor.process(FlashSaleEventFixtures.TOPIC, fixtures.json(),
                envelope -> writer.write(FlashSaleReservedEvent.from(envelope), "DH2612250001", 15_000)))
                        .isInstanceOf(FlashSaleOrderWriter.WriteBudgetExceededException.class);

        for (String table : new String[] {"orders", "order_items", "order_status_history", "outbox_events"}) {
            assertThat(count(table)).as(table).isZero();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                fixtures.eventId())).isZero();
    }
}

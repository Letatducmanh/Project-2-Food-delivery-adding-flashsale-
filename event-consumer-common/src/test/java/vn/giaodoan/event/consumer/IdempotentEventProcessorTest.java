package vn.giaodoan.event.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import vn.giaodoan.event.consumer.support.ConsumerIntegrationTest;

/**
 * Khung Idempotent Consumer (US1 kịch bản 9–12, FR-020–FR-023, SC-003; research.md D137). Bộ xử lý thử ĐẾM số lần được
 * gọi và ghi một dòng vào bảng {@code test_effects} mỗi lần chạy, để thấy nghiệp vụ có bị chạy hai lần hay bị rollback
 * không. Đây là test mục tiêu của đột biến M1 (bỏ kiểm trùng) và M2 (ghi {@code processed_events} ngoài giao dịch).
 */
class IdempotentEventProcessorTest extends ConsumerIntegrationTest {

    private static final String TOPIC = "order-events";

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    ProcessedEventStore store;

    private final AtomicInteger calls = new AtomicInteger();

    /** Bộ xử lý thử: đếm, rồi ghi hiệu ứng trong giao dịch đang có. */
    private final EventHandler countingHandler = event -> {
        calls.incrementAndGet();
        jdbc.update("INSERT INTO test_effects (event_id) VALUES (?)", event.eventId());
    };

    @BeforeEach
    void resetCounter() {
        calls.set(0);
    }

    private static String message(UUID eventId, String eventType) {
        return "{\"eventId\":\"" + eventId + "\",\"eventType\":\"" + eventType + "\",\"orderId\":41}";
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    @Test
    void theSameEventDeliveredTenTimesInARowIsHandledOnce() {
        UUID eventId = UUID.randomUUID();

        for (int i = 0; i < 10; i++) {
            processor.process(TOPIC, message(eventId, "OrderCreated"), countingHandler);
        }

        assertThat(calls).hasValue(1);
        assertThat(count("test_effects")).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT event_id, topic, event_type FROM processed_events")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("event_id", eventId)
                        .containsEntry("topic", TOPIC)
                        .containsEntry("event_type", "OrderCreated"));
    }

    @Test
    void theHandlerReceivesTheParsedEnvelope() {
        UUID eventId = UUID.randomUUID();
        List<EventEnvelope> seen = new ArrayList<>();

        processor.process(TOPIC, message(eventId, "OrderCompleted"), seen::add);

        assertThat(seen).singleElement().satisfies(envelope -> {
            assertThat(envelope.eventId()).isEqualTo(eventId);
            assertThat(envelope.eventType()).isEqualTo("OrderCompleted");
            assertThat(envelope.topic()).isEqualTo(TOPIC);
            assertThat(envelope.payload().get("orderId").asLong()).isEqualTo(41);
        });
    }

    @Test
    void tenConcurrentDeliveriesOfTheSameEventAreHandledOnceWithoutDuplicateKeyErrors() throws Exception {
        UUID eventId = UUID.randomUUID();
        String value = message(eventId, "OrderCreated");
        CountDownLatch start = new CountDownLatch(1);
        EventHandler slowHandler = event -> {
            countingHandler.handle(event);
            sleep(200); // giữ giao dịch mở để các lần giao khác thật sự chồng lên nhau
        };
        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                Callable<Void> task = () -> {
                    start.await();
                    processor.process(TOPIC, value, slowHandler);
                    return null;
                };
                futures.add(pool.submit(task));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS); // ném lại nếu luồng nào gặp lỗi (kể cả lỗi trùng khóa)
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(calls).hasValue(1);
        assertThat(count("test_effects")).isEqualTo(1);
        assertThat(count("processed_events")).isEqualTo(1);
    }

    @Test
    void aHandlerFailureRollsBackBothTheEffectAndTheProcessedMarkSoARedeliveryIsHandled() {
        UUID eventId = UUID.randomUUID();
        String value = message(eventId, "OrderCreated");
        AtomicBoolean failNext = new AtomicBoolean(true);
        EventHandler failingOnce = event -> {
            countingHandler.handle(event);
            if (failNext.getAndSet(false)) {
                throw new IllegalStateException("lỗi nghiệp vụ thử");
            }
        };

        assertThatThrownBy(() -> processor.process(TOPIC, value, failingOnce))
                .isInstanceOf(IllegalStateException.class);
        assertThat(count("processed_events")).as("processed_events sau lần lỗi").isZero();
        assertThat(count("test_effects")).as("hiệu ứng sau lần lỗi").isZero();

        processor.process(TOPIC, value, failingOnce);

        assertThat(calls).hasValue(2);
        assertThat(count("processed_events")).isEqualTo(1);
        assertThat(count("test_effects")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{không phải json",
        "[]",
        "{\"eventType\":\"OrderCreated\",\"orderId\":41}",
        "{\"eventId\":\"\",\"eventType\":\"OrderCreated\"}",
        "{\"eventId\":\"41\",\"eventType\":\"OrderCreated\"}",
        "{\"eventId\":123,\"eventType\":\"OrderCreated\"}",
        "{\"eventId\":\"3f2b6c1e-9a4d-4c2e-8f7a-1b2c3d4e5f60\"}",
        "{\"eventId\":\"3f2b6c1e-9a4d-4c2e-8f7a-1b2c3d4e5f60\",\"eventType\":\"  \"}"})
    void anInvalidEnvelopeIsRejectedWithoutWritingAnything(String value) {
        assertThatThrownBy(() -> processor.process(TOPIC, value, countingHandler))
                .isInstanceOf(InvalidEventException.class);

        assertThat(calls).hasValue(0);
        assertThat(count("processed_events")).isZero();
        assertThat(count("test_effects")).isZero();
    }

    @Test
    void aNullValueIsRejected() {
        assertThatThrownBy(() -> processor.process(TOPIC, null, countingHandler))
                .isInstanceOf(InvalidEventException.class);
        assertThat(count("processed_events")).isZero();
    }

    @Test
    void markingAnEventOutsideATransactionIsRefused() {
        assertThatThrownBy(() -> store.tryMarkProcessed(UUID.randomUUID(), TOPIC, "OrderCreated"))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(count("processed_events")).isZero();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

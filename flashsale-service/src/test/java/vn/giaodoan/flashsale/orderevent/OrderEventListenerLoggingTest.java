package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.CannotCreateTransactionException;

import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.flashsale.release.DependencyUnavailableException;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OrderEventFixtures;
import vn.giaodoan.flashsale.support.OutboxFixtures;

/**
 * Một dòng {@code WARN} đã làm sạch trước khi ném lỗi sẽ vào topic thông điệp hỏng (tính năng 015; research.md D232, bổ
 * sung ở P1b). Đẩy vào topic thành công thì spring-kafka không ghi dòng nào, nên dòng này là dấu vết duy nhất.
 */
class OrderEventListenerLoggingTest {

    private static final String MARK = OutboxFixtures.MARKS[0];
    private static final UUID RESERVATION = UUID.fromString("3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33");

    private final IdempotentEventProcessor processor = mock(IdempotentEventProcessor.class);
    private final OrderEventListener listener = new OrderEventListener(processor, mock(OrderEventHandler.class),
            JsonMapper.builder().build());

    private record Outcome(Throwable thrown, List<String> warnings, String log) {
    }

    private Outcome deliver(String value) {
        return deliver(value, 0);
    }

    private Outcome deliver(String value, long offset) {
        try (LogCapture logs = new LogCapture()) {
            Throwable thrown = catchThrowable(() -> listener
                    .onMessage(new ConsumerRecord<>(OrderEventFixtures.TOPIC, 0, offset, "412", value)));
            String text = logs.text();
            return new Outcome(thrown,
                    text.lines().filter(line -> line.startsWith("WARN vn.giaodoan.flashsale.orderevent.")).toList(),
                    text);
        }
    }

    private void processorThrows(RuntimeException ex) {
        doThrow(ex).when(processor).process(any(), any(), any());
    }

    private static OrderEventFixtures event() {
        return OrderEventFixtures.flashSale("OrderCreated", 412, RESERVATION).with("recipientName", MARK);
    }

    @Test
    void aBrokenMessageIsWarnedOnceWithOnlyTheCleanedFields() {
        OrderEventFixtures event = event();
        processorThrows(new InvalidEventException("Thiếu orderId " + MARK, new IllegalStateException(MARK)));

        Outcome outcome = deliver(event.json());

        assertThat(outcome.thrown()).isInstanceOf(InvalidEventException.class);
        assertThat(outcome.warnings()).singleElement().asString().contains("reservationId=" + RESERVATION)
                .contains("eventId=" + event.eventId()).contains("lỗi=InvalidEventException").contains("sqlState=-");
        assertThat(outcome.log()).doesNotContain(OutboxFixtures.MARKS);
    }

    @Test
    void anyOtherErrorIsWarnedWithItsClassAndSqlStateAndRethrownWithoutCause() {
        OrderEventFixtures event = event();
        processorThrows(new DataIntegrityViolationException("Failing row contains (" + MARK + ")",
                new SQLException("Failing row contains (" + MARK + ")", "23514")));

        Outcome outcome = deliver(event.json());

        assertThat(outcome.thrown()).isInstanceOf(OrderEventFailedException.class).hasNoCause();
        assertThat(outcome.thrown().getMessage()).contains("sqlState=23514").doesNotContain(MARK);
        assertThat(outcome.warnings()).singleElement().asString().contains("reservationId=" + RESERVATION)
                .contains("eventId=" + event.eventId()).contains("lỗi=DataIntegrityViolationException")
                .contains("sqlState=23514");
        assertThat(outcome.log()).doesNotContain(OutboxFixtures.MARKS);
    }

    @Test
    void valuesThatAreNotUuidsAreNeverPrinted() {
        processorThrows(new InvalidEventException("eventId không phải UUID: " + MARK));

        Outcome outcome = deliver(event().with("eventId", MARK).with("reservationId", MARK).json());

        assertThat(outcome.thrown().getMessage()).doesNotContain(MARK);
        assertThat(outcome.warnings()).singleElement().asString().contains("reservationId=?").contains("eventId=?");
        assertThat(outcome.log()).doesNotContain(OutboxFixtures.MARKS);
    }

    @Test
    void aMessageThatIsNotJsonIsStillWarned() {
        processorThrows(new InvalidEventException("Thông điệp không phải JSON hợp lệ"));

        Outcome outcome = deliver(MARK);

        assertThat(outcome.warnings()).singleElement().asString().contains("reservationId=?").contains("eventId=?");
        assertThat(outcome.log()).doesNotContain(OutboxFixtures.MARKS);
    }

    // ---------------------------------------------------------------- phụ thuộc tạm thời (T052)

    @Test
    void anUnavailableRedisIsWarnedOnlyAtTheFirstAttempt() {
        OrderEventFixtures event = event();
        processorThrows(new DependencyUnavailableException("Redis không dùng được " + RESERVATION));

        Outcome first = deliver(event.json());
        Outcome second = deliver(event.json());
        Outcome third = deliver(event.json());

        assertThat(first.thrown()).isInstanceOf(DependencyUnavailableException.class).hasNoCause();
        assertThat(third.thrown()).isInstanceOf(DependencyUnavailableException.class);
        assertThat(first.warnings()).singleElement().asString().contains("Đang chờ Redis")
                .contains("reservationId=" + RESERVATION).contains("eventId=" + event.eventId());
        assertThat(second.warnings()).isEmpty();
        assertThat(third.warnings()).isEmpty();
    }

    @Test
    void anUnavailableDatabaseIsRetriedAsADependencyAndIsWarnedOnce() {
        OrderEventFixtures event = event();
        processorThrows(new CannotCreateTransactionException(MARK, new SQLException(MARK, "08006")));

        Outcome first = deliver(event.json());
        Outcome second = deliver(event.json());

        assertThat(first.thrown()).isInstanceOf(DependencyUnavailableException.class).hasNoCause();
        assertThat(first.thrown().getMessage()).contains("sqlState=08006").doesNotContain(MARK);
        assertThat(first.warnings()).singleElement().asString().contains("Đang chờ cơ sở dữ liệu")
                .contains("reservationId=" + RESERVATION).contains("lỗi=CannotCreateTransactionException");
        assertThat(second.warnings()).isEmpty();
        assertThat(first.log() + second.log()).doesNotContain(OutboxFixtures.MARKS);
    }

    @Test
    void theNextMessageThatHasToWaitIsWarnedAgain() {
        processorThrows(new DependencyUnavailableException("x"));
        assertThat(deliver(event().json(), 0).warnings()).hasSize(1);
        assertThat(deliver(event().json(), 1).warnings()).hasSize(1);
        doNothing().when(processor).process(any(), any(), any());
        assertThat(deliver(event().json(), 1).warnings()).isEmpty();
        processorThrows(new DependencyUnavailableException("x"));

        assertThat(deliver(event().json(), 1).warnings()).hasSize(1);
    }

    @Test
    void aProcessedMessageIsNotWarned() {
        Outcome outcome = deliver(event().json());

        assertThat(outcome.thrown()).isNull();
        assertThat(outcome.warnings()).isEmpty();
    }
}

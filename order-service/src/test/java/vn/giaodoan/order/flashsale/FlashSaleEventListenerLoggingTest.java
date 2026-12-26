package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.sql.SQLException;
import java.util.List;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.order.cart.CartStoreUnavailableException;
import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.LogCapture;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Một dòng {@code WARN} đã làm sạch trước khi ném lỗi sẽ vào topic thông điệp hỏng; phụ thuộc tạm thời thì không ghi ở
 * mức {@code WARN} mỗi lần thử (tính năng 015; research.md D230, bổ sung ở P1b).
 */
class FlashSaleEventListenerLoggingTest {

    private static final String LINE = "WARN vn.giaodoan.order.flashsale.FlashSaleEventListener ";

    private final FlashSaleOrderService service = mock(FlashSaleOrderService.class);
    private final FlashSaleEventListener listener = new FlashSaleEventListener(service, JsonMapper.builder().build());

    private record Outcome(Throwable thrown, List<String> warnings, String log) {
    }

    private Outcome deliver(String value) {
        try (LogCapture logs = new LogCapture()) {
            Throwable thrown = catchThrowable(() -> listener
                    .onMessage(new ConsumerRecord<>(FlashSaleEventFixtures.TOPIC, 0, 0, "144", value)));
            String text = logs.text();
            return new Outcome(thrown, text.lines().filter(line -> line.startsWith(LINE)).toList(), text);
        }
    }

    private void serviceThrows(RuntimeException ex) {
        doThrow(ex).when(service).process(any(), any());
    }

    @Test
    void aBrokenMessageIsWarnedOnceWithOnlyTheCleanedFields() {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        serviceThrows(new InvalidEventException("Thiếu salePrice " + FlashSaleEventFixtures.NAME_MARK));

        Outcome outcome = deliver(event.json());

        assertThat(outcome.thrown()).isInstanceOf(InvalidEventException.class);
        assertThat(outcome.warnings()).singleElement().asString()
                .contains("reservationId=" + event.reservationId()).contains("eventId=")
                .doesNotContain("eventId=?").contains("lỗi=InvalidEventException").contains("sqlState=-");
        assertThat(outcome.log()).doesNotContain(FlashSaleEventFixtures.MARKS);
    }

    @Test
    void anyOtherErrorIsWarnedWithItsClassAndSqlState() {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        serviceThrows(new DataIntegrityViolationException(
                "Failing row contains (" + FlashSaleEventFixtures.NAME_MARK + ")",
                new SQLException("Failing row contains (" + FlashSaleEventFixtures.NAME_MARK + ")", "23514")));

        Outcome outcome = deliver(event.json());

        assertThat(outcome.thrown()).isInstanceOf(FlashSaleEventFailedException.class).hasNoCause();
        assertThat(outcome.warnings()).singleElement().asString()
                .contains("reservationId=" + event.reservationId())
                .contains("lỗi=DataIntegrityViolationException").contains("sqlState=23514");
        assertThat(outcome.log()).doesNotContain(FlashSaleEventFixtures.MARKS);
    }

    @Test
    void aTemporaryDependencyFailureIsNotWarned() {
        String value = FlashSaleEventFixtures.reserved().json();

        for (RuntimeException failure : List.of(new CartStoreUnavailableException(), new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.RESTAURANT_SERVICE_UNAVAILABLE, "tạm"))) {
            serviceThrows(failure);

            Outcome outcome = deliver(value);

            assertThat(outcome.thrown()).isInstanceOf(FlashSaleDependencyUnavailableException.class);
            assertThat(outcome.warnings()).isEmpty();
        }
    }

    @Test
    void aProcessedMessageIsNotWarned() {
        Outcome outcome = deliver(FlashSaleEventFixtures.reserved().json());

        assertThat(outcome.thrown()).isNull();
        assertThat(outcome.warnings()).isEmpty();
    }
}

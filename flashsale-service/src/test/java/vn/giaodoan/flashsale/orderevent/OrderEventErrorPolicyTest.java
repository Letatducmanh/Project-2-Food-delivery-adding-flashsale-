package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;

import vn.giaodoan.event.consumer.ConsumerErrorHandlers;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.flashsale.config.OrderEventConsumerConfig;
import vn.giaodoan.flashsale.config.OrderEventRetryProperties;
import vn.giaodoan.flashsale.release.DependencyUnavailableException;

/**
 * Thử lại theo loại lỗi của bên nhận {@code order-events} (tính năng 015, T052; FR-209; research.md D232, D244): kiểm trên
 * chính bộ xử lý lỗi mà {@link OrderEventConsumerConfig} dựng, không cần Kafka.
 */
class OrderEventErrorPolicyTest {

    private static final Duration DEPENDENCY_INTERVAL = Duration.ofMillis(300);
    private static final Duration OTHER_INTERVAL = Duration.ofSeconds(1);

    @SuppressWarnings("unchecked")
    private final KafkaOperations<Object, Object> template = mock(KafkaOperations.class);
    private final MessageListenerContainer container = mock(MessageListenerContainer.class);
    private final DefaultErrorHandler handler = handler();

    private DefaultErrorHandler handler() {
        when(template.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
        // Khoảng nghỉ giữa hai lần thử chỉ chờ khi container còn chạy
        when(container.isRunning()).thenReturn(true);
        return (DefaultErrorHandler) new OrderEventConsumerConfig().orderEventsErrorHandler(
                new ConsumerErrorHandlers(template),
                new OrderEventConsumerConfig.RetryProperties(OTHER_INTERVAL, 3),
                new OrderEventRetryProperties(DEPENDENCY_INTERVAL));
    }

    /** Một lần thử thất bại: {@code true} khi bộ xử lý bỏ cuộc và chuyển bản ghi sang topic thông điệp hỏng. */
    private boolean givesUp(RuntimeException failure) {
        ConsumerRecord<String, String> record = new ConsumerRecord<>(OrderEventConsumerConfig.ORDER_EVENTS, 0, 7,
                "412", "{}");
        return handler.handleOne(new ListenerExecutionFailedException("lỗi", failure), record, mock(Consumer.class),
                container);
    }

    private boolean givesUpAfterWaiting(RuntimeException failure, Duration atLeast) {
        long start = System.nanoTime();
        boolean givenUp = givesUp(failure);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(atLeast.minusMillis(20));
        return givenUp;
    }

    private static RuntimeException dependency() {
        return new DependencyUnavailableException("x");
    }

    private static RuntimeException other() {
        return new OrderEventFailedException("x");
    }

    @Test
    void anUnavailableDependencyIsRetriedWithoutLimitAtTheConfiguredInterval() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            assertThat(givesUpAfterWaiting(dependency(), DEPENDENCY_INTERVAL)).as("lần %s", attempt).isFalse();
        }
        verify(template, never()).send(any(ProducerRecord.class));
    }

    @Test
    void aBrokenMessageGoesToTheDeadLetterTopicAtOnce() {
        assertThat(givesUp(new InvalidEventException("x"))).isTrue();
        verify(template).send(any(ProducerRecord.class));
    }

    @Test
    void anotherFailureIsGivenUpAtTheThirdAttemptOneSecondApart() {
        assertThat(givesUpAfterWaiting(other(), OTHER_INTERVAL)).isFalse();
        assertThat(givesUpAfterWaiting(other(), OTHER_INTERVAL)).isFalse();
        assertThat(givesUp(other())).isTrue();
        verify(template).send(any(ProducerRecord.class));
    }

    @Test
    void theAttemptCountStartsOverWhenTheKindOfFailureChanges() {
        assertThat(givesUp(other())).isFalse();
        assertThat(givesUp(other())).isFalse();
        assertThat(givesUp(dependency())).isFalse();
        assertThat(givesUp(other())).isFalse();
        assertThat(givesUp(other())).isFalse();
        assertThat(givesUp(other())).isTrue();
    }
}

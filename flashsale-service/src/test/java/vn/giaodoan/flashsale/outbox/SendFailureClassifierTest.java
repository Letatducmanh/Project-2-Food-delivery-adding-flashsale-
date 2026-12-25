package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.ExecutionException;

import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.InvalidTopicException;
import org.apache.kafka.common.errors.NetworkException;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import vn.giaodoan.flashsale.outbox.SendFailureClassifier.Kind;

/**
 * Phân loại lỗi gửi (tính năng 014, T073; sao mẫu order-service, D215): lỗi thuộc cây {@code RetriableException} của Kafka là lỗi tạm thời (mất kết nối,
 * hết thời gian chờ: không tăng {@code retry_count}, FR-303); mọi lỗi khác là lỗi của chính thông điệp (FR-302). Là test
 * mục tiêu của đột biến P2.
 */
class SendFailureClassifierTest {

    static Throwable[] temporary() {
        return new Throwable[] {
            new TimeoutException("Expiring 1 record(s) for flashsale-events-0"),
            new NetworkException("Disconnected from node 1"),
            new ExecutionException(new TimeoutException("hết giờ")),
            new KafkaException("bọc", new NetworkException("mất kết nối")),
            new org.springframework.kafka.KafkaException("Send failed", new TimeoutException("hết giờ")),
            new org.springframework.kafka.KafkaException("Send failed",
                    new ExecutionException(new KafkaException(new TimeoutException("hết giờ"))))
        };
    }

    static Throwable[] message() {
        return new Throwable[] {
            new RecordTooLargeException("The message is 2000 bytes"),
            new SerializationException("không mã hóa được"),
            new InvalidTopicException("tên topic sai"),
            new ExecutionException(new RecordTooLargeException("quá lớn")),
            new org.springframework.kafka.KafkaException("Send failed", new RecordTooLargeException("quá lớn")),
            new IllegalStateException("lỗi không phải của Kafka"),
            new KafkaException("lỗi Kafka chung, không thử lại")
        };
    }

    @ParameterizedTest
    @MethodSource("temporary")
    void retriableKafkaErrorsAreTemporaryEvenWhenWrapped(Throwable error) {
        assertThat(SendFailureClassifier.classify(error)).isEqualTo(Kind.TEMPORARY);
    }

    @ParameterizedTest
    @MethodSource("message")
    void everyOtherErrorIsAMessageError(Throwable error) {
        assertThat(SendFailureClassifier.classify(error)).isEqualTo(Kind.MESSAGE);
    }

    @Test
    void aCauseCycleDoesNotLoopForever() {
        RuntimeException outer = new RuntimeException("ngoài");
        RuntimeException inner = new RuntimeException("trong", outer);
        outer.initCause(inner);

        assertThat(SendFailureClassifier.classify(outer)).isEqualTo(Kind.MESSAGE);
    }

    @Test
    void theErrorTextNamesTheKafkaExceptionAndIsCutTo500Characters() {
        String text = SendFailureClassifier.describe(new org.springframework.kafka.KafkaException("Send failed",
                new RecordTooLargeException("y".repeat(800))));

        assertThat(text).startsWith(RecordTooLargeException.class.getName() + ": ");
        assertThat(text).hasSize(500);
    }
}

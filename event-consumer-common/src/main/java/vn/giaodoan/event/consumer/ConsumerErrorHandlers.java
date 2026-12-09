package vn.giaodoan.event.consumer;

import java.time.Duration;

import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Dựng bộ xử lý lỗi cho bên nhận (research.md D138): lỗi tạm thời được thử lại tối đa {@code maxAttempts} lần (tính cả
 * lần đầu), cách nhau {@code interval}; hết lượt, hoặc gặp {@link InvalidEventException} ngay lần đầu, thì thông điệp
 * (giữ nguyên khóa và giá trị) được đẩy sang {@code <topic>.<groupId>.DLT}, cùng partition, kèm header lỗi của Spring
 * Kafka, rồi bên nhận đi tiếp. Mỗi nhóm bên nhận có topic thông điệp hỏng riêng.
 */
public class ConsumerErrorHandlers {

    private final KafkaOperations<?, ?> template;

    public ConsumerErrorHandlers(KafkaOperations<?, ?> template) {
        this.template = template;
    }

    /** Tên topic thông điệp hỏng của một nhóm bên nhận, ví dụ {@code order-events.payment-service.DLT}. */
    public static String deadLetterTopic(String topic, String groupId) {
        return topic + "." + groupId + ".DLT";
    }

    /**
     * @param groupId     nhóm bên nhận (phần giữa của tên topic thông điệp hỏng)
     * @param interval    khoảng chờ giữa hai lần thử
     * @param maxAttempts số lần thử tối đa, tính cả lần đầu; phải ≥ 1
     */
    public DefaultErrorHandler create(String groupId, Duration interval, int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts phải ≥ 1");
        }
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
                (record, exception) -> new TopicPartition(deadLetterTopic(record.topic(), groupId),
                        record.partition()));
        // FixedBackOff đếm số lần THỬ LẠI (sau lần đầu)
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(interval.toMillis(), maxAttempts - 1L));
        handler.addNotRetryableExceptions(InvalidEventException.class);
        return handler;
    }
}

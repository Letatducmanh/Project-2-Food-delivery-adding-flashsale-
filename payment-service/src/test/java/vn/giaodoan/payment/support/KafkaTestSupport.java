package vn.giaodoan.payment.support;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Predicate;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Kafka 4.3.1 thật cho test của bộ phát outbox payment-service (research.md D143, D154), cùng image với Docker Compose. Mẫu
 * theo {@code KafkaTestSupport} của order-service.
 *
 * <ul>
 *   <li>Container dùng chung cả JVM là {@code PaymentIntegrationTest.KAFKA}: test thường <b>tái dùng</b>, không tạo container
 *       thứ hai.</li>
 *   <li>{@link #newContainer()}: container RIÊNG cho lớp test cần tạm dừng Kafka; không bao giờ tạm dừng container chung.</li>
 *   <li>{@link #pause}/{@link #unpause}: giả lập Kafka ngừng bằng lệnh Docker {@code pause} (dừng rồi chạy lại làm đổi
 *       cổng ánh xạ, client không nối lại được).</li>
 *   <li>{@link #read}: đọc một topic từ đầu bằng một nhóm mới.</li>
 * </ul>
 */
public final class KafkaTestSupport {

    public static final String IMAGE = "apache/kafka:4.3.1";

    private KafkaTestSupport() {
    }

    /** Container riêng, đã khởi động. */
    public static KafkaContainer newContainer() {
        KafkaContainer container = new KafkaContainer(IMAGE);
        container.start();
        return container;
    }

    public static void pause(KafkaContainer container) {
        container.getDockerClient().pauseContainerCmd(container.getContainerId()).exec();
    }

    public static void unpause(KafkaContainer container) {
        container.getDockerClient().unpauseContainerCmd(container.getContainerId()).exec();
    }

    /** Một thông điệp đã đọc. */
    public record Message(String key, String value, int partition, long offset) {
    }

    /**
     * Đọc {@code topic} từ đầu tới khi {@code done} thỏa trên danh sách đã đọc, hoặc hết {@code maxWait}. Muốn đọc hết những
     * gì đang có (ví dụ để khẳng định một thông điệp KHÔNG có), truyền {@code done} luôn sai và một {@code maxWait} ngắn.
     */
    public static List<Message> read(KafkaContainer container, String topic, Duration maxWait,
            Predicate<List<Message>> done) {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, container.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-reader-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<Message> messages = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + maxWait.toNanos();
            while (!done.test(messages) && System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(300))) {
                    messages.add(new Message(record.key(), record.value(), record.partition(), record.offset()));
                }
            }
        }
        return messages;
    }
}

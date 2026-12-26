package vn.giaodoan.flashsale.support;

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
 * Kafka 4.3.1 thật cho test của bộ phát outbox (tính năng 014, T072; sao mẫu order-service), cùng image với Docker Compose.
 *
 * <ul>
 *   <li>{@link #shared()}: container dùng chung cả JVM test, khởi động một lần (Ryuk dọn khi thoát).</li>
 *   <li>{@link #pausable()}: container RIÊNG cho các lớp test cần tạm dừng Kafka (các lớp chạy lần lượt nên dùng chung một
 *       container; lớp nào tạm dừng phải chạy lại sau mỗi test); không bao giờ tạm dừng container chung.</li>
 *   <li>{@link #newContainer()}: container MỚI cho một lớp bật bộ nghe (tính năng 015): các lớp dùng chung nhóm bên nhận
 *       nên chung một Kafka thì giành partition của nhau; người gọi tự dừng.</li>
 *   <li>{@link #pause}/{@link #unpause}: giả lập Kafka ngừng bằng lệnh Docker {@code pause}; không dừng rồi chạy lại vì
 *       cổng ánh xạ đổi, client không nối lại được.</li>
 *   <li>{@link #read}: đọc một topic từ đầu bằng một nhóm mới.</li>
 * </ul>
 */
public final class KafkaTestSupport {

    public static final String IMAGE = "apache/kafka:4.3.1";

    private static final KafkaContainer SHARED = new KafkaContainer(IMAGE);

    static {
        SHARED.start();
    }

    private KafkaTestSupport() {
    }

    public static KafkaContainer shared() {
        return SHARED;
    }

    /** Khởi động khi có lớp đầu tiên cần tới. */
    private static final class Pausable {

        private static final KafkaContainer CONTAINER = new KafkaContainer(IMAGE);

        static {
            CONTAINER.start();
        }
    }

    public static KafkaContainer pausable() {
        return Pausable.CONTAINER;
    }

    /** Container mới đã khởi động; người gọi chịu trách nhiệm dừng (ví dụ bean có {@code destroyMethod = "stop"}). */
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
